package com.zyproject.site;

/** Reads the cookies of a request and writes the one cookie a reply may set. */
final class Cookies {
    private Cookies() {
    }

    /** The value of the cookie with the name, or null when the request carries none. */
    static String value(String header, String name) {
        if (header == null) {
            return null;
        }
        for (String cookie : header.split(";")) {
            int equals = cookie.indexOf('=');
            if (equals > 0 && cookie.substring(0, equals).trim().equals(name)) {
                return cookie.substring(equals + 1).trim();
            }
        }
        return null;
    }

    /**
     * A cookie that scripts cannot read and that is not sent when another site makes the browser post a form here.
     * maxAge is in seconds, and 0 takes the cookie away.
     */
    static String set(String name, String value, long maxAge, boolean secure) {
        return name + "=" + value + "; Path=/; Max-Age=" + maxAge + "; HttpOnly; SameSite=Lax"
                + (secure ? "; Secure" : "");
    }
}
