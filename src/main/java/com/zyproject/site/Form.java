package com.zyproject.site;

import java.nio.charset.StandardCharsets;
import java.net.URLDecoder;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;

/** The fields of a form a browser submitted, in the one format the forms of this site use. */
final class Form {
    private static final Pattern KIND = Pattern.compile("application/x-www-form-urlencoded\\s*(?:;.*)?",
            Pattern.CASE_INSENSITIVE);
    private final Map<String, String> values = new HashMap<>();

    private Form() {
    }

    /** Reads the body. When it is not a form of this site, or holds an escape that cannot be read, says so. */
    static Form parse(byte[] body, String contentType) {
        Form form = new Form();
        if (body.length == 0) {
            return form;
        }
        if (contentType == null || !KIND.matcher(contentType).matches()) {
            throw HttpException.wrongFormKind();
        }
        for (String pair : new String(body, StandardCharsets.UTF_8).split("&")) {
            int equals = pair.indexOf('=');
            try {
                form.values.putIfAbsent(
                        URLDecoder.decode(equals < 0 ? pair : pair.substring(0, equals), StandardCharsets.UTF_8),
                        equals < 0 ? "" : URLDecoder.decode(pair.substring(equals + 1), StandardCharsets.UTF_8));
            } catch (IllegalArgumentException notAnEscape) {
                throw HttpException.unreadableForm();
            }
        }
        return form;
    }

    /** What was typed in the field, or an empty string when the form has no such field. */
    String value(String name) {
        String value = values.get(name);
        return value == null ? "" : value;
    }

    /** Whether the form repeats the secret of the page it was opened from. */
    boolean carries(String secret) {
        String repeated = values.get("csrf");
        return secret != null && repeated != null && MessageDigest.isEqual(
                secret.getBytes(StandardCharsets.UTF_8), repeated.getBytes(StandardCharsets.UTF_8));
    }
}
