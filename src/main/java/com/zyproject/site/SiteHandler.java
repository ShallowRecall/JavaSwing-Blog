package com.zyproject.site;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.zyproject.domain.Image;
import com.zyproject.domain.User;
import com.zyproject.service.ImageService;
import com.zyproject.service.NotFoundException;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Answers each request with a page, one of the site's two static files, a picture an article shows, the reply to
 * a form, or an error page. A failure is logged and shown as a plain error page; what it reported never reaches
 * the visitor. A request that promises a body nobody reads is dropped, because waiting for it would keep a
 * worker busy.
 */
public final class SiteHandler implements HttpHandler {
    private static final System.Logger LOG = System.getLogger("com.zyproject.site");
    /** The pages run no scripts, and load nothing but their own files and images. */
    private static final String CONTENT_POLICY = "default-src 'none'; style-src 'self'; img-src 'self' https; "
            + "base-uri 'none'; form-action 'self'; frame-ancestors 'none'";
    /** The name a browser asks for: a host name, an address in brackets, and a port. */
    private static final Pattern HOST = Pattern.compile("(?:[A-Za-z0-9.-]+|\\[[0-9A-Fa-f:]+])(?::[0-9]{1,5})?");
    /** How long, in seconds, the secret of the forms for signing in and up stays in its cookie. */
    private static final long FORM_SECRET_AGE = 86_400;

    private final SiteConfig config;
    private final SitePages pages;
    private final Assets assets;
    private final VisitorActions actions;
    private final Sessions sessions;
    /** The pictures kept with the blog; null for a site that keeps none, which then has no picture to show. */
    private final ImageService images;

    public SiteHandler(SiteConfig config, SitePages pages, Assets assets, VisitorActions actions,
                       Sessions sessions) {
        this(config, pages, assets, actions, sessions, null);
    }

    public SiteHandler(SiteConfig config, SitePages pages, Assets assets, VisitorActions actions,
                       Sessions sessions, ImageService images) {
        this.config = config;
        this.pages = pages;
        this.assets = assets;
        this.actions = actions;
        this.sessions = sessions;
        this.images = images;
    }

    /** The same site, which also answers with the pictures that images keeps. */
    SiteHandler withImages(ImageService images) {
        return new SiteHandler(config, pages, assets, actions, sessions, images);
    }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        String method = exchange.getRequestMethod();
        boolean post = method.equals("POST");
        Visitor visitor = Visitor.NONE;
        Reply reply;
        try {
            if (!post && declaresBody(exchange.getRequestHeaders())) {
                exchange.close();
                return;
            }
            visitor = visitor(exchange);
            reply = post
                    ? actions.handle(path(exchange), form(exchange), visitor, siteUrl(exchange),
                    clientAddress(exchange), secure(exchange))
                    : get(exchange, visitor);
        } catch (HttpException expected) {
            reply = Reply.page(expected.status(),
                    pages.error(visitor, expected.status(), expected.title(), expected.text()));
        } catch (NotFoundException missing) {
            reply = Reply.page(404, pages.error(visitor, 404, "没有找到这篇文章", "它可能已经下线，或者地址写错了。"));
        } catch (RuntimeException failure) {
            // The path alone: the query of the page that confirms an address carries a token that may still work.
            LOG.log(System.Logger.Level.ERROR,
                    "The request " + method + " " + path(exchange) + " could not be answered", failure);
            reply = Reply.page(500, pages.error(visitor, 500, "页面暂时无法显示", "请稍后再试。"));
        }
        // A HEAD reply carries the page's headers and none of its body.
        send(exchange, method.equals("HEAD") ? reply.withoutBody() : reply);
    }

    private Reply get(HttpExchange exchange, Visitor visitor) {
        String method = exchange.getRequestMethod();
        if (!method.equals("GET") && !method.equals("HEAD")) {
            throw HttpException.methodNotAllowed();
        }
        String path = path(exchange);
        Map<String, String> query = query(exchange.getRequestURI());
        String siteUrl = siteUrl(exchange);
        if (path.equals("/")) {
            return Reply.page(200, pages.home(siteUrl, visitor, page(query)));
        }
        if (path.equals("/search")) {
            String keyword = query.getOrDefault("q", "");
            // A search without words is the whole list, which lives at the home page.
            return keyword.isBlank() ? Reply.redirect("/")
                    : Reply.page(200, pages.search(siteUrl, visitor, keyword, page(query)));
        }
        if (path.equals("/login") || path.equals("/register")) {
            return gate(path, exchange, visitor, query);
        }
        if (path.equals("/verify")) {
            return verify(exchange, visitor, query);
        }
        if (path.equals("/static/site.css")) {
            return assets.stylesheet();
        }
        // Chrome asks for /favicon.ico whatever the page says, so it is answered with the picture too.
        if (path.equals("/favicon.ico") || path.equals("/favicon.png")) {
            return assets.picture();
        }
        if (path.equals("/favicon.svg")) {
            return assets.drawing();
        }
        if (path.equals("/feed.xml")) {
            return Reply.content(Feed.TYPE, pages.feed(siteUrl).getBytes(StandardCharsets.UTF_8));
        }
        if (path.equals("/robots.txt")) {
            return Reply.content("text/plain; charset=utf-8",
                    pages.robots(siteUrl).getBytes(StandardCharsets.UTF_8));
        }
        if (path.equals("/sitemap.xml")) {
            return Reply.content(Sitemap.TYPE, pages.sitemap(siteUrl).getBytes(StandardCharsets.UTF_8));
        }
        if (path.startsWith("/image/")) {
            return image(path.substring("/image/".length()));
        }
        int page = page(query);
        if (path.startsWith("/category/")) {
            return Reply.page(200,
                    pages.category(siteUrl, visitor, decode(path.substring("/category/".length())), page));
        }
        if (path.startsWith("/tag/")) {
            return Reply.page(200, pages.tag(siteUrl, visitor, decode(path.substring("/tag/".length())), page));
        }
        if (path.startsWith("/article/")) {
            return Reply.page(200,
                    pages.article(siteUrl, visitor, articleId(path.substring("/article/".length()))));
        }
        throw HttpException.noPage();
    }

    /**
     * The bytes of a picture an article shows, by the number it was kept under. A picture is never changed under
     * its number, so a browser is told it may keep the bytes for a year. They are read again for every request
     * and forgotten after it.
     */
    private Reply image(String raw) {
        if (images == null || raw.length() > 18 || !raw.chars().allMatch(c -> c >= '0' && c <= '9')) {
            throw HttpException.noPage();
        }
        Image picture = images.find(Long.parseLong(raw)).orElse(null);
        if (picture == null) {
            throw HttpException.noPage();
        }
        return Reply.kept(picture.contentType(), picture.content());
    }

    /**
     * The page for signing in or signing up. Its form carries a secret that also sits in a cookie of the same
     * browser, so the form only works there. Whoever is signed in already is sent on to where they were going.
     * Where sign-up is closed, the page says so instead of offering the form.
     */
    private Reply gate(String path, HttpExchange exchange, Visitor visitor, Map<String, String> query) {
        String back = VisitorActions.back(query.getOrDefault("back", "/"));
        if (visitor.signedIn()) {
            return Reply.redirect(path.equals("/login") ? back : "/");
        }
        if (path.equals("/register") && config.signUp() == SignUpMode.CLOSED) {
            return Reply.page(200, pages.signUpClosed());
        }
        // A secret the browser already holds is used again, so that a second page kept open keeps working.
        String secret = Tokens.looksRight(visitor.csrf()) ? visitor.csrf() : Tokens.fresh();
        String html = path.equals("/login") ? pages.signIn(secret, back, "") : pages.signUp(secret, "", "");
        return Reply.page(200, html)
                .withCookie(Cookies.set(Tokens.COOKIE, secret, FORM_SECRET_AGE, secure(exchange)));
    }

    /**
     * The page about the letter that confirms an address, where sign-up asks for one. Opened with the token of a
     * letter that is still good, it holds the one button that confirms the address and signs the browser in as
     * that account, whoever it was signed in as. The token is only looked up here and not used, so that a mail
     * program opening the link before its reader does uses nothing up. A token that is wrong, used or run out
     * gets the page that says so, with the form that asks for the letter again.
     */
    private Reply verify(HttpExchange exchange, Visitor visitor, Map<String, String> query) {
        if (config.signUp() != SignUpMode.VERIFIED) {
            throw HttpException.noPage();
        }
        String token = query.getOrDefault("token", "");
        if (token.isEmpty() && visitor.signedIn()) {
            return Reply.redirect("/");
        }
        // A secret the browser already holds is used again, so that a second page kept open keeps working.
        String secret = Tokens.looksRight(visitor.csrf()) ? visitor.csrf() : Tokens.fresh();
        String html = token.isEmpty() ? pages.verify(secret, "", "")
                : actions.behind(token).isPresent() ? pages.confirmAddress(secret, token, visitor.signedIn())
                : pages.verifyBadLink(secret);
        Reply reply = Reply.page(200, html);
        // The secret of a form is kept in a cookie for a stranger alone; a session carries its own.
        return visitor.signedIn() ? reply
                : reply.withCookie(Cookies.set(Tokens.COOKIE, secret, FORM_SECRET_AGE, secure(exchange)));
    }

    /**
     * Where the site is, as the request names it: the host that was asked for and the scheme it came over. The
     * feed, the sitemap, and the address a page names as its own all need the whole address, because each is read
     * where there is no page to resolve a relative one against. A host that is not one falls back to the address
     * the site listens on.
     */
    private String siteUrl(HttpExchange exchange) {
        String host = exchange.getRequestHeaders().getFirst("Host");
        if (host == null || !HOST.matcher(host).matches()) {
            return config.url(exchange.getLocalAddress().getPort());
        }
        return (secure(exchange) ? "https://" : "http://") + host;
    }

    /** Who is asking: the account of the session cookie while it is still good, and else a stranger. */
    private Visitor visitor(HttpExchange exchange) {
        String cookies = exchange.getRequestHeaders().getFirst("Cookie");
        Optional<Sessions.Session> session = sessions.get(Cookies.value(cookies, Sessions.COOKIE));
        if (session.isPresent()) {
            return new Visitor(session.get().token(), session.get().user(), session.get().csrf());
        }
        String secret = Cookies.value(cookies, Tokens.COOKIE);
        return new Visitor(null, null, Tokens.looksRight(secret) ? secret : null);
    }

    /** The form of a POST, whose body {@link SiteServer} has read. */
    private static Form form(HttpExchange exchange) {
        byte[] body = (byte[]) exchange.getAttribute(SiteServer.BODY);
        return Form.parse(body == null ? new byte[0] : body,
                exchange.getRequestHeaders().getFirst("Content-Type"));
    }

    /**
     * Where the request came from. A reverse proxy is believed about it only when it is trusted, and its list is
     * then read from the right: every proxy appends the address it saw itself, so the last address was written by
     * the trusted proxy and each one before it by the proxy in front of that, as far as there are any. The
     * addresses of the proxies named in trusted-proxies are stepped over, and the first address beyond them is the
     * visitor's. Anything else ends the walk at the trusted proxy's own address: an entry that is not an address,
     * because nothing to the left of it can be told from what a visitor made up, and a list of nothing but trusted
     * proxies, as when there is no list at all.
     */
    private String clientAddress(HttpExchange exchange) {
        String peer = exchange.getRemoteAddress().getAddress().getHostAddress();
        String forwarded = config.trustProxy() ? exchange.getRequestHeaders().getFirst("X-Forwarded-For") : null;
        if (forwarded == null) {
            return peer;
        }
        String[] hops = forwarded.split(",", -1);
        for (int i = hops.length - 1; i >= 0; i--) {
            InetAddress hop = AddressRange.address(hops[i]);
            if (hop == null) {
                break;
            }
            if (config.trustedProxies().stream().noneMatch(range -> range.contains(hop))) {
                return hop.getHostAddress();
            }
        }
        return peer;
    }

    /**
     * Whether the request came encrypted: straight in, or over HTTPS on its way to at least one trusted proxy.
     * A proxy writes the scheme of the connection it received into X-Forwarded-Proto, alone or next to the ones
     * before it, so the place a value has says nothing about who wrote it: an https anywhere is believed, and an
     * http only when it is everywhere. The most a visitor gains by forging an https is a cookie of their own
     * marked Secure; a forged http takes the mark from nobody on HTTPS, because their proxy's own https stays.
     */
    private boolean secure(HttpExchange exchange) {
        String scheme = exchange.getRequestURI().getScheme();
        if (scheme != null && scheme.equalsIgnoreCase("https")) {
            return true;
        }
        if (!config.trustProxy()) {
            return false;
        }
        List<String> forwarded = exchange.getRequestHeaders().get("X-Forwarded-Proto");
        if (forwarded == null) {
            return false;
        }
        for (String line : forwarded) {
            for (String hop : line.split(",")) {
                if (hop.strip().equalsIgnoreCase("https")) {
                    return true;
                }
            }
        }
        return false;
    }

    /** GET and HEAD carry no body, so one that is promised is not from a browser opening a page. */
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
        if (reply.cookie() != null) {
            headers.set("Set-Cookie", reply.cookie());
        }
        exchange.sendResponseHeaders(reply.status(), reply.body().length == 0 ? -1 : reply.body().length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(reply.body());
        }
    }
}
