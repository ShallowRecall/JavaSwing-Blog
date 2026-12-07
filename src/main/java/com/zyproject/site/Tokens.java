package com.zyproject.site;

import com.zyproject.security.Secrets;

/** The secrets that travel in a cookie and in a form of this site; see {@link Secrets} for how they are made. */
final class Tokens {
    /** The cookie that carries the secret of the forms for a visitor without an account. */
    static final String COOKIE = "blog_form";

    private Tokens() {
    }

    static String fresh() {
        return Secrets.fresh();
    }

    /** What may be kept of a token without being able to sign anybody in. */
    static String hash(String token) {
        return Secrets.hash(token);
    }

    /** Whether a value has the shape of a secret made here, so that anything else found in its place is ignored. */
    static boolean looksRight(String value) {
        return Secrets.looksRight(value);
    }
}
