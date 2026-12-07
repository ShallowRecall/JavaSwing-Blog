package com.zyproject.site;

import com.zyproject.domain.Article;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/** The feed, in RSS 2.0, by which a reader follows the site without opening it. */
final class Feed {
    static final String TYPE = "application/rss+xml; charset=utf-8";
    private static final Pattern UNPRINTABLE = Pattern.compile("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F]");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("EEE, dd MMM yyyy HH:mm:ss 'GMT'",
            Locale.ENGLISH).withZone(ZoneOffset.UTC);

    private Feed() {
    }

    /**
     * The feed of the articles, oldest last. siteUrl is where the site is, as the request names it, without a
     * slash at the end; published says when each article first went public.
     */
    static String xml(String siteUrl, String title, String description, List<Article> latest,
                      Map<Long, Instant> published) {
        StringBuilder out = new StringBuilder("""
                <?xml version="1.0" encoding="UTF-8"?>
                <rss version="2.0" xmlns:content="http://purl.org/rss/1.0/modules/content/"
                xmlns:atom="http://www.w3.org/2005/Atom">
                <channel>
                <title>%s</title>
                <link>%s/</link>
                <description>%s</description>
                <language>zh-cn</language>
                <atom:link href="%s/feed.xml" rel="self" type="application/rss+xml"/>
                """.formatted(xml(title), xml(siteUrl), xml(description), xml(siteUrl)));
        for (Article article : latest) {
            String link = siteUrl + "/article/" + article.id();
            Instant date = published.getOrDefault(article.id(), article.createdAt());
            out.append("""
                    <item>
                    <title>%s</title>
                    <link>%s</link>
                    <guid isPermaLink="true">%s</guid>
                    <pubDate>%s</pubDate>
                    <description>%s</description>
                    <content:encoded>%s</content:encoded>
                    </item>
                    """.formatted(xml(article.title()), xml(link), xml(link),
                    date == null ? "" : DATE.format(date), xml(Html.excerpt(article.content(), 280)),
                    xml(Html.body(article.content()))));
        }
        return out.append("</channel>\n</rss>\n").toString();
    }

    /** Text for an element: escaped, and without the control characters XML has no way to write. */
    private static String xml(String text) {
        return Html.esc(UNPRINTABLE.matcher(text).replaceAll("")).strip();
    }
}
