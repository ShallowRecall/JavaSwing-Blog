package com.zyproject.site;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.StringJoiner;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A browser in the tests. It holds the cookies the site gives it and sends them back, and it never follows a
 * redirect by itself, so that a test sees every reply.
 */
final class Browser {
    private static final Pattern SECRET_FIELD = Pattern.compile("name=\"csrf\" value=\"([^\"]+)\"");
    private final HttpClient client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build();
    private String site;
    /** The secret of the forms for signing in and up, and the session, as the site set them in cookies. */
    private String formSecret;
    private String session;
    /** What a reverse proxy would add; nothing unless a test puts a proxy in front. */
    boolean overHttps;
    String forwardedFor;
    /** The whole X-Forwarded-Proto a chain of proxies would leave, for a test that writes it itself. */
    String forwardedProto;

    /** Points the browser at the site a test has started. */
    Browser visits(SiteServer server) {
        return visits(server.url());
    }

    /** Points the browser at a site that is already listening at the address, without a slash at the end. */
    Browser visits(String address) {
        site = address;
        return this;
    }

    String formSecret() {
        return formSecret;
    }

    String session() {
        return session;
    }

    /** Puts a session cookie back, such as a copy of one that was taken away. */
    Browser session(String token) {
        session = token;
        return this;
    }

    HttpResponse<String> get(String path) throws Exception {
        return send(asking(path, true).GET().build());
    }

    HttpResponse<String> post(String path, String... fields) throws Exception {
        return send(asking(path, true).header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form(fields))).build());
    }

    /** The same form, from a browser that never opened the page, so it holds no cookie. */
    HttpResponse<String> postWithoutCookies(String path, String... fields) throws Exception {
        return send(asking(path, false).header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form(fields))).build());
    }

    HttpResponse<String> raw(String path, String contentType, String body) throws Exception {
        return send(asking(path, true).header("Content-Type", contentType)
                .POST(HttpRequest.BodyPublishers.ofString(body)).build());
    }

    /** The page at the path, after checking that it was given. */
    String body(String path) throws Exception {
        HttpResponse<String> reply = get(path);
        assertEquals(200, reply.statusCode(), path);
        return reply.body();
    }

    /** Opens the sign-up page and submits it, as a browser without a session does. */
    HttpResponse<String> signUp(String username, String password, String confirm) throws Exception {
        session = null;
        assertEquals(200, get("/register").statusCode());
        return post("/register", "csrf", formSecret, "username", username, "password", password, "confirm", confirm);
    }

    /** The secret that the forms of a page carry. */
    static String secretOf(String page) {
        Matcher matcher = SECRET_FIELD.matcher(page);
        assertTrue(matcher.find(), "the page carries a form with its secret");
        return matcher.group(1);
    }

    private static String form(String... fields) {
        StringJoiner body = new StringJoiner("&");
        for (int i = 0; i < fields.length; i += 2) {
            body.add(Html.query(fields[i]) + "=" + Html.query(fields[i + 1]));
        }
        return body.toString();
    }

    private HttpRequest.Builder asking(String path, boolean withCookies) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(site + path));
        StringJoiner jar = new StringJoiner("; ");
        if (formSecret != null) {
            jar.add(Tokens.COOKIE + "=" + formSecret);
        }
        if (session != null) {
            jar.add(Sessions.COOKIE + "=" + session);
        }
        String held = jar.toString();
        if (withCookies && !held.isEmpty()) {
            builder.header("Cookie", held);
        }
        if (forwardedFor != null) {
            builder.header("X-Forwarded-For", forwardedFor);
        }
        if (forwardedProto != null) {
            builder.header("X-Forwarded-Proto", forwardedProto);
        }
        if (overHttps) {
            builder.header("X-Forwarded-Proto", "https");
        }
        return builder;
    }

    private HttpResponse<String> send(HttpRequest request) throws Exception {
        HttpResponse<String> reply = client.send(request, HttpResponse.BodyHandlers.ofString());
        reply.headers().allValues("Set-Cookie").forEach(this::keep);
        return reply;
    }

    /** Puts whatever the reply set into the jar; a cookie taken away leaves the jar. */
    private void keep(String setCookie) {
        String pair = setCookie.split(";", 2)[0];
        String name = pair.substring(0, pair.indexOf('='));
        String value = pair.substring(pair.indexOf('=') + 1);
        if (name.equals(Tokens.COOKIE)) {
            formSecret = value.isEmpty() ? null : value;
        }
        if (name.equals(Sessions.COOKIE)) {
            session = value.isEmpty() ? null : value;
        }
    }
}
