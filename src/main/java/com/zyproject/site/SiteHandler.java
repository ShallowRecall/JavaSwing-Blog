package com.zyproject.site;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.zyproject.service.NotFoundException;

import java.io.IOException;
import java.io.OutputStream;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * Answers each request with a page, one of the site's two static files, or an error page.
 * A failure is logged and shown as a plain error page; what it reported never reaches the visitor.
 * A request that promises a body is dropped, because waiting for it would keep a worker busy.
 */
public final class SiteHandler implements HttpHandler {
    private static final System.Logger LOG = System.getLogger("com.zyproject.site");
    /** The pages run no scripts and load nothing from other sites. */
    private static final String CONTENT_POLICY = "default-src 'none'; style-src 'self'; img-src 'self'; "
            + "base-uri 'none'; form-action 'self'; frame-ancestors 'none'";

    private final SitePages pages;
    private final Assets assets;

    public SiteHandler(SitePages pages, Assets assets) {
        this.pages = pages;
        this.assets = assets;
    }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        if (declaresBody(exchange.getRequestHeaders())) {
            exchange.close();
            return;
        }
        Reply reply;
        try {
            reply = route(exchange);
        } catch (HttpException expected) {
            reply = Reply.page(expected.status(), pages.error(expected.status(), expected.title(), expected.text()));
        } catch (NotFoundException missing) {
            HttpException noArticle = HttpException.noArticle();
            reply = Reply.page(404, pages.error(404, noArticle.title(), noArticle.text()));
        } catch (RuntimeException failure) {
            LOG.log(System.Logger.Level.ERROR, "The page " + exchange.getRequestURI() + " could not be built", failure);
            reply = Reply.page(500, pages.error(500, "页面暂时无法显示", "请稍后再试。"));
        }
        // A HEAD reply carries the page's headers and none of its body.
        send(exchange, exchange.getRequestMethod().equals("HEAD") ? reply.withoutBody() : reply);
    }

    private Reply route(HttpExchange exchange) {
        String method = exchange.getRequestMethod();
        if (!method.equals("GET") && !method.equals("HEAD")) {
            throw HttpException.methodNotAllowed();
        }
        return route(path(exchange), query(exchange.getRequestURI()));
    }

    private Reply route(String path, Map<String, String> query) {
        if (path.equals("/")) {
            return Reply.page(200, pages.home(page(query)));
        }
        if (path.equals("/search")) {
            String keyword = query.getOrDefault("q", "");
            // A search without words is the whole list, which lives at the home page.
            return keyword.isBlank() ? Reply.redirect("/") : Reply.page(200, pages.search(keyword, page(query)));
        }
        if (path.equals("/static/site.css")) {
            return assets.stylesheet();
        }
        if (path.equals("/favicon.svg")) {
            return assets.icon();
        }
        int page = page(query);
        if (path.startsWith("/category/")) {
            return Reply.page(200, pages.category(decode(path.substring("/category/".length())), page));
        }
        if (path.startsWith("/tag/")) {
            return Reply.page(200, pages.tag(decode(path.substring("/tag/".length())), page));
        }
        if (path.startsWith("/article/")) {
            return Reply.page(200, pages.article(articleId(path.substring("/article/".length()))));
        }
        throw HttpException.noPage();
    }

    /** Visitors send GET and HEAD, which carry no body, so a promised body is not from a browser opening a page. */
    private static boolean declaresBody(Headers headers) {
        String encoding = headers.getFirst("Transfer-Encoding");
        if (encoding != null && !encoding.isBlank()) {
            return true;
        }
        String length = headers.getFirst("Content-Length");
        if (length == null) {
            return false;
        }
        try {
            return Long.parseLong(length.trim()) > 0;
        } catch (NumberFormatException unparseable) {
            return true;
        }
    }

    /** The path without a trailing slash, so that "/category/java/" and "/category/java" are one page. */
    private static String path(HttpExchange exchange) {
        String path = exchange.getRequestURI().getRawPath();
        if (path == null || path.isEmpty()) {
            return "/";
        }
        return path.length() > 1 && path.endsWith("/") ? path.substring(0, path.length() - 1) : path;
    }

    /** Decodes the escapes of one path segment. A plus is a plus here; it only means a space in a query string. */
    private static String decode(String raw) {
        return URLDecoder.decode(raw.replace("+", "%2B"), StandardCharsets.UTF_8);
    }

    private static long articleId(String raw) {
        boolean digits = !raw.isEmpty() && raw.length() <= 18
                && raw.chars().allMatch(c -> c >= '0' && c <= '9');
        if (!digits) {
            throw HttpException.noArticle();
        }
        return Long.parseLong(raw);
    }

    /** The query string's values. When a name is given twice, the first value is used. */
    static Map<String, String> query(URI uri) {
        String raw = uri.getRawQuery();
        if (raw == null || raw.isEmpty()) {
            return Map.of();
        }
        Map<String, String> values = new HashMap<>();
        for (String pair : raw.split("&")) {
            int equals = pair.indexOf('=');
            String name = URLDecoder.decode(equals < 0 ? pair : pair.substring(0, equals), StandardCharsets.UTF_8);
            values.putIfAbsent(name, equals < 0 ? "" : URLDecoder.decode(pair.substring(equals + 1),
                    StandardCharsets.UTF_8));
        }
        return values;
    }

    /** The page asked for; 1 for anything that is not a whole number. */
    static int page(Map<String, String> query) {
        try {
            return Integer.parseInt(query.getOrDefault("page", "1").trim());
        } catch (NumberFormatException notANumber) {
            return 1;
        }
    }

    private static void send(HttpExchange exchange, Reply reply) throws IOException {
        Headers headers = exchange.getResponseHeaders();
        headers.set("Content-Type", reply.contentType());
        headers.set("Content-Security-Policy", CONTENT_POLICY);
        headers.set("X-Content-Type-Options", "nosniff");
        headers.set("Cache-Control", reply.cacheControl());
        if (reply.readOnly()) {
            headers.set("Allow", "GET, HEAD");
        }
        if (reply.location() != null) {
            headers.set("Location", reply.location());
        }
        exchange.sendResponseHeaders(reply.status(), reply.body().length == 0 ? -1 : reply.body().length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(reply.body());
        }
    }
}
