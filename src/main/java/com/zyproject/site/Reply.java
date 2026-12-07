package com.zyproject.site;

import java.nio.charset.StandardCharsets;

/** What is sent back for one request. */
record Reply(int status, String contentType, byte[] body, String cacheControl, String location, boolean readOnly) {
    static Reply page(int status, String html) {
        return new Reply(status, "text/html; charset=utf-8", html.getBytes(StandardCharsets.UTF_8), "no-cache",
                null, status == 405);
    }

    static Reply redirect(String location) {
        return new Reply(302, "text/html; charset=utf-8", new byte[0], "no-cache", location, false);
    }

    static Reply asset(String contentType, byte[] body) {
        return new Reply(200, contentType, body, "public, max-age=300", null, false);
    }

    /** The same reply for a HEAD request, which carries the headers and none of the body. */
    Reply withoutBody() {
        return new Reply(status, contentType, new byte[0], cacheControl, location, readOnly);
    }
}
