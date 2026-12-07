package com.zyproject.site;

import com.zyproject.domain.Article;
import com.zyproject.domain.ArticleStatus;
import com.zyproject.domain.Category;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FeedTest {
    private static final String ATOM = "http://www.w3.org/2005/Atom";
    private static final String CONTENT = "http://purl.org/rss/1.0/modules/content/";
    private static final Instant MONDAY = Instant.parse("2026-12-07T08:00:00Z");

    @Test
    void theFeedIsWellFormedXmlThatNamesEachArticleAndWhenItWentPublic() throws Exception {
        Article first = article(5, "第一篇 <b> & \"more\"", "第一段\n\n    select 1;\n\n第二段", MONDAY);
        Article second = article(6, "第二篇", "内容 \u0001\u0007", MONDAY.plusSeconds(60));

        String feed = Feed.xml("https://blog.example", "博客 & 朋友", "一句话简介", List.of(second, first),
                Map.of(5L, MONDAY, 6L, MONDAY.plusSeconds(60)));

        Document document = read(feed);
        Element channel = first(document, "channel");
        assertEquals("rss", document.getDocumentElement().getTagName());
        assertEquals("博客 & 朋友", first(channel, "title").getTextContent());
        assertEquals("https://blog.example/", first(channel, "link").getTextContent());
        assertEquals("https://blog.example/feed.xml",
                ((Element) document.getElementsByTagNameNS(ATOM, "link").item(0)).getAttribute("href"));
        List<Element> items = List.of((Element) document.getElementsByTagName("item").item(0),
                (Element) document.getElementsByTagName("item").item(1));
        assertEquals(2, document.getElementsByTagName("item").getLength());
        assertEquals("第二篇", first(items.get(0), "title").getTextContent());
        assertEquals("https://blog.example/article/6", first(items.get(0), "link").getTextContent());
        assertEquals("https://blog.example/article/6", first(items.get(0), "guid").getTextContent());
        assertEquals("Mon, 07 Dec 2026 08:01:00 GMT", first(items.get(0), "pubDate").getTextContent());
        assertEquals("https://blog.example/article/5", first(items.get(1), "link").getTextContent());
        // The HTML of the article travels as text and comes back out as HTML, as the article page shows it.
        String html = ((Element) items.get(1).getElementsByTagNameNS(CONTENT, "encoded").item(0)).getTextContent();
        assertEquals(Html.body("第一段\n\n    select 1;\n\n第二段").strip(), html);
        assertTrue(html.startsWith("<p>第一段</p>") && html.contains("<pre><code>select 1;"), html);
        assertEquals("内容", first(items.get(0), "description").getTextContent());
        assertEquals("第一篇 <b> & \"more\"", first(items.get(1), "title").getTextContent());
        assertFalse(feed.contains("\u0001"));
        assertTrue(feed.contains("type=\"application/rss+xml\""));
    }

    @Test
    void anArticleWhoseDateIsUnknownHasNoneRatherThanADateInventedForIt() throws Exception {
        String feed = Feed.xml("http://localhost:8080", "博客", "", List.of(article(1, "只有创建时间", "内容", null)),
                Map.of());

        Element channel = first(read(feed), "channel");
        assertEquals("", first(first(channel, "item"), "pubDate").getTextContent());
        assertEquals("http://localhost:8080/article/1", first(first(channel, "item"), "link").getTextContent());
    }

    private static Document read(String feed) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        return factory.newDocumentBuilder()
                .parse(new ByteArrayInputStream(feed.getBytes(StandardCharsets.UTF_8)));
    }

    private static Element first(Document document, String tag) {
        return (Element) document.getElementsByTagName(tag).item(0);
    }

    private static Element first(Element parent, String tag) {
        return (Element) parent.getElementsByTagName(tag).item(0);
    }

    private static Article article(long id, String title, String content, Instant updated) {
        return new Article(id, 1, "作者", title, content, ArticleStatus.PUBLISHED,
                new Category(1, "笔记", "notes", ""), Set.of(), updated, updated);
    }
}
