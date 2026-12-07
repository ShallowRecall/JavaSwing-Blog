package com.zyproject.site;

import java.nio.charset.StandardCharsets;

/** What is sent back for one request. */
record Reply(int status, String contentType, byte[] body, String cacheControl, String location, boolean readOnly,
             String cookie) {
    static Reply page(int status, String html) {
        return new Reply(status, "text/html; charset=utf-8", html.getBytes(StandardCharsets.UTF_8), "no-cache",
                null, status == 405, null);
    }

    static Reply redirect(String location) {
        return new Reply(302, "text/html; charset=utf-8", new byte[0], "no-cache", location, false, null);
    }

    /** The answer to a submitted form: it sends the browser on to a page, which it can then open again on its own. */
    static Reply afterForm(String location, String cookie) {
        return new Reply(303, "text/html; charset=utf-8", new byte[0], "no-cache", location, false, cookie);
    }

    static Reply asset(String contentType, byte[] body) {
        return new Reply(200, contentType, body, "public, max-age=300", null, false, null);
    }

    /**
     * Something asked for by a number that always holds the same bytes, such as a picture an article shows: a
     * browser may keep it for a year without asking again. Read by GET or HEAD.
     */
    static Reply kept(String contentType, byte[] body) {
        return new Reply(200, contentType, body, "public, max-age=31536000, immutable", null, true, null);
    }

    /** Something a program reads rather than a browser, such as the feed: always read afresh, and by GET or HEAD. */
    static Reply content(String contentType, byte[] body) {
        return new Reply(200, contentType, body, "no-cache", null, true, null);
    }

    Reply withCookie(String cookie) {
        return new Reply(status, contentType, body, cacheControl, location, readOnly, cookie);
    }

    /** The same reply for a HEAD request, which carries the headers and none of the body. */
    Reply withoutBody() {
        return new Reply(status, contentType, new byte[0], cacheControl, location, readOnly, cookie);
    }
}
