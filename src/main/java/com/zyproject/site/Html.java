package com.zyproject.site;

import org.commonmark.Extension;
import org.commonmark.ext.gfm.tables.TablesExtension;
import org.commonmark.node.AbstractVisitor;
import org.commonmark.node.Block;
import org.commonmark.node.Code;
import org.commonmark.node.CustomNode;
import org.commonmark.node.FencedCodeBlock;
import org.commonmark.node.HardLineBreak;
import org.commonmark.node.HtmlBlock;
import org.commonmark.node.HtmlInline;
import org.commonmark.node.IndentedCodeBlock;
import org.commonmark.node.Node;
import org.commonmark.node.SoftLineBreak;
import org.commonmark.node.Text;
import org.commonmark.parser.Parser;
import org.commonmark.renderer.html.DefaultUrlSanitizer;
import org.commonmark.renderer.html.HtmlRenderer;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.regex.Pattern;

/** Turns stored text into text that is safe to put in a page. */
final class Html {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd")
            .withZone(ZoneId.systemDefault());
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
            .withZone(ZoneId.systemDefault());
    private static final List<Extension> EXTENSIONS = List.of(TablesExtension.create());
    /** The library documents the parser and the renderer as built once and then used from several threads. */
    private static final Parser PARSER = Parser.builder().extensions(EXTENSIONS).build();
    private static final HtmlRenderer RENDERER = HtmlRenderer.builder()
            .extensions(EXTENSIONS)
            .softbreak("<br>")
            .escapeHtml(true)
            .sanitizeUrls(true)
            .urlSanitizer(new DefaultUrlSanitizer(List.of("http", "https", "mailto")))
            .build();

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

    private static final Pattern UNPRINTABLE = Pattern.compile("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F]");

    /** Text for an element of an XML document: escaped, and without the control characters XML has no way to write. */
    static String xml(String text) {
        return esc(UNPRINTABLE.matcher(text).replaceAll("")).strip();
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

    /**
     * The opening of a text on one line, with its whitespace collapsed and an ellipsis where it was cut. It holds
     * the words a reader sees, without the marks that format them.
     */
    static String excerpt(String text, int limit) {
        String line = plain(text).replaceAll("\\s+", " ").strip();
        if (line.length() <= limit) {
            return line;
        }
        int end = Character.isHighSurrogate(line.charAt(limit - 1)) ? limit - 1 : limit;
        return line.substring(0, end).stripTrailing() + "…";
    }

    /** The words of a text as a reader sees them, without the marks that give them their format. */
    private static String plain(String text) {
        StringBuilder out = new StringBuilder();
        AbstractVisitor words = new AbstractVisitor() {
            // A block is followed by a space, so that it does not run into the next one. What a link, an image, or
            // an emphasis holds belongs to its sentence, which is why it is not set apart.
            @Override
            protected void visitChildren(Node parent) {
                for (Node node = parent.getFirstChild(); node != null; node = node.getNext()) {
                    node.accept(this);
                    if (node instanceof Block || node instanceof CustomNode) {
                        out.append(' ');
                    }
                }
            }

            @Override
            public void visit(Text node) {
                out.append(node.getLiteral());
            }

            @Override
            public void visit(Code node) {
                out.append(node.getLiteral());
            }

            @Override
            public void visit(FencedCodeBlock node) {
                out.append(node.getLiteral());
            }

            @Override
            public void visit(IndentedCodeBlock node) {
                out.append(node.getLiteral());
            }

            @Override
            public void visit(HtmlInline node) {
                out.append(node.getLiteral());
            }

            @Override
            public void visit(HtmlBlock node) {
                out.append(node.getLiteral());
            }

            @Override
            public void visit(SoftLineBreak node) {
                out.append(' ');
            }

            @Override
            public void visit(HardLineBreak node) {
                out.append(' ');
            }
        };
        PARSER.parse(text).accept(words);
        return out.toString();
    }

    /**
     * The text of an article as HTML, rendered from its Markdown: headings, emphasis, lists, quotations, tables,
     * links, images, and code, fenced or on lines indented by a tab or by four spaces. A line break inside a
     * paragraph stays a line break, as authors press Enter to break a line. HTML in the text is shown as text, and
     * a link or an image keeps its address only when that address is relative or uses http, https, or mailto.
     */
    static String body(String text) {
        return RENDERER.render(PARSER.parse(text));
    }
}
