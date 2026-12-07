package com.zyproject.site;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.regex.Pattern;

/** Secrets that travel in a cookie and in a form: 32 random bytes, written with characters a cookie can hold. */
final class Tokens {
    /** The cookie that carries the secret of the forms for a visitor without an account. */
    static final String COOKIE = "blog_form";
    private static final Pattern SHAPE = Pattern.compile("[A-Za-z0-9_-]{43}");
    private static final SecureRandom RANDOM = new SecureRandom();

    private Tokens() {
    }

    static String fresh() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /**
     * What may be kept of a token without being able to sign anybody in: its digest, which cannot be turned back
     * into the token.
     */
    static String hash(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("This Java has no SHA-256", e);
        }
    }

    /** Whether a value has the shape of a secret made here, so that anything else found in its place is ignored. */
    static boolean looksRight(String value) {
        return value != null && SHAPE.matcher(value).matches();
    }
}
