package com.zyproject.site;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/** Turns stored text into text that is safe to put in a page. */
final class Html {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd")
            .withZone(ZoneId.systemDefault());
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
            .withZone(ZoneId.systemDefault());

    private Html() {
    }

    /** Escapes text for an element, or for an attribute between double quotes. */
    static String esc(String text) {
        if (text == null) {
            return "";
        }
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            switch (c) {
                case '&' -> out.append("&amp;");
                case '<' -> out.append("&lt;");
                case '>' -> out.append("&gt;");
                case '"' -> out.append("&quot;");
                case '\'' -> out.append("&#39;");
                default -> out.append(c);
            }
        }
        return out.toString();
    }

    static String date(Instant instant) {
        return instant == null ? "" : DATE.format(instant);
    }

    static String dateTime(Instant instant) {
        return instant == null ? "" : DATE_TIME.format(instant);
    }

    /** How long a text takes to read, at about 400 characters a minute and never less than a minute. */
    static int minutes(String text) {
        return Math.max(1, Math.round(text.strip().length() / 400f));
    }

    /** Encodes one path segment, such as a category alias, so that any character is safe in a URL. */
    static String segment(String value) {
        StringBuilder out = new StringBuilder();
        for (byte raw : value.getBytes(StandardCharsets.UTF_8)) {
            int b = raw & 0xFF;
            boolean plain = b >= 'a' && b <= 'z' || b >= 'A' && b <= 'Z' || b >= '0' && b <= '9'
                    || b == '-' || b == '.' || b == '_' || b == '~';
            if (plain) {
                out.append((char) b);
            } else {
                out.append('%').append(String.format("%02X", b));
            }
        }
        return out.toString();
    }

    /** Encodes a value for a query string, where a space becomes a plus. */
    static String query(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    /** The opening of a text on one line, with its whitespace collapsed and an ellipsis where it was cut. */
    static String excerpt(String text, int limit) {
        String line = text.strip().replaceAll("\\s+", " ");
        if (line.length() <= limit) {
            return line;
        }
        int end = Character.isHighSurrogate(line.charAt(limit - 1)) ? limit - 1 : limit;
        return line.substring(0, end).stripTrailing() + "…";
    }

    /**
     * The text of an article as HTML. Lines indented by a tab or by four spaces form a code block, and every other
     * line is shown as written, with its line breaks.
     */
    static String body(String text) {
        StringBuilder out = new StringBuilder();
        List<String> run = new ArrayList<>();
        boolean code = false;
        for (String line : text.replace("\r\n", "\n").split("\n", -1)) {
            boolean indented = line.startsWith("\t") || line.startsWith("    ");
            if (indented != code && !run.isEmpty()) {
                appendBlock(out, run, code);
            }
            code = indented;
            run.add(indented ? line.replaceFirst("^(?: {4}|\t)", "") : line);
        }
        appendBlock(out, run, code);
        return out.toString();
    }

    /** The blank lines around a block are what keep it apart from its neighbours, so they are not part of it. */
    private static void appendBlock(StringBuilder out, List<String> run, boolean code) {
        String block = String.join("\n", run).strip();
        if (!block.isEmpty()) {
            out.append(code ? "<pre><code>" + esc(block) + "</code></pre>" : "<p>" + esc(block) + "</p>");
        }
        run.clear();
    }
}
