package com.zyproject.site;

import com.zyproject.domain.ArticleStatus;
import com.zyproject.domain.Category;
import com.zyproject.domain.Tag;
import com.zyproject.repository.DataAccessException;
import com.zyproject.service.ArticleService;
import com.zyproject.service.CommentService;
import com.zyproject.service.LikeService;
import com.zyproject.service.TaxonomyService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.IOException;
import java.net.InetAddress;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.LogManager;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The site as a browser meets it: a real server on a free port, fed by in-memory repositories. */
class SiteHandlerTest {
    private static final Category NOTES = new Category(1, "学习笔记", "学习", "关于学习的文章");
    private static final Tag JAVA = new Tag(1, "Java", "java", "");
    private static final Instant MONDAY = Instant.parse("2026-12-07T08:00:00Z");
    private static final String NOTES_PATH = "/category/%E5%AD%A6%E4%B9%A0";
    private static final String CONTENT_SECURITY_POLICY = "default-src 'none'; style-src 'self'; img-src 'self' https; "
            + "base-uri 'none'; form-action 'self'; frame-ancestors 'none'";

    private final SiteFakes.Articles articles = new SiteFakes.Articles();
    private final SiteFakes.Comments comments = new SiteFakes.Comments();
    private final SiteFakes.Likes likes = new SiteFakes.Likes();
    private final List<Category> categories = new ArrayList<>(List.of(NOTES));
    private final List<Tag> tags = new ArrayList<>(List.of(JAVA));
    private static final HttpClient client = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NEVER).build();
    private SiteServer server;

    @BeforeEach
    void start() throws IOException {
        SiteConfig config = new SiteConfig("127.0.0.1", 0, "测试博客", "一句话简介");
        server = SiteServer.start(config, 2, SiteWiring.handler(config, new ArticleService(articles),
                new CommentService(comments), new LikeService(likes),
                new TaxonomyService(() -> categories, () -> tags), new SiteFakes.Users(), Instant::now));
    }

    @AfterEach
    void stop() {
        server.close();
    }

    @Test
    void homeListsPublishedArticlesNewestFirst() throws Exception {
        long older = articles.add(ArticleStatus.PUBLISHED, "旧文章", "旧内容 <b>", NOTES, MONDAY, JAVA);
        long newer = articles.add(ArticleStatus.PUBLISHED, "新文章", "新内容", NOTES, MONDAY.plusSeconds(86_400), JAVA);
        articles.add(ArticleStatus.DRAFT, "草稿标题", "草稿内容", NOTES, MONDAY.plusSeconds(172_800));
        articles.add(ArticleStatus.OFFLINE, "下线标题", "下线内容", NOTES, MONDAY.plusSeconds(172_800));

        HttpResponse<String> reply = get("GET", "/");
        String page = reply.body();

        assertEquals(200, reply.statusCode());
        assertTrue(page.indexOf("新文章") < page.indexOf("旧文章"));
        assertFalse(page.contains("草稿标题"));
        assertFalse(page.contains("下线标题"));
        assertEquals(ArticleStatus.PUBLISHED, articles.lastQuery.status());
        assertEquals("updated_at", articles.lastQuery.sortBy());
        assertTrue(articles.lastQuery.descending());
        assertTrue(page.contains("<title>测试博客</title>"));
        assertTrue(page.contains("href=\"/article/" + newer + "\""));
        assertTrue(page.contains("<link rel=\"stylesheet\" href=\"/static/site.css\">"));
        assertTrue(page.contains("共 2 篇文章"));
        assertTrue(page.contains("一句话简介"));
    }

    @Test
    void articleShowsItsTextCommentsAndLikes() throws Exception {
        long id = articles.add(ArticleStatus.PUBLISHED, "标题 & 更多", "第一段\n\n    select 1;\n\n第二段", NOTES,
                MONDAY, JAVA);
        comments.add(id, "读者甲", "写得不错 <script>");
        likes.counts.put(id, 1L);

        String page = body("/article/" + id);

        assertTrue(page.contains("<h1 class=\"article__title\">标题 &amp; 更多</h1>"));
        assertTrue(page.contains("<p>第一段</p>\n<pre><code>select 1;\n</code></pre>\n<p>第二段</p>\n"));
        assertTrue(page.contains("读者甲"));
        assertTrue(page.contains("写得不错 &lt;script&gt;"));
        assertTrue(page.contains("1 人喜欢"));
        assertTrue(page.contains("约 1 分钟"));
        assertTrue(page.contains("href=\"/tag/java\">Java</a>"));
    }

    @Test
    void anArticleWrittenInMarkdownComesOutRendered() throws Exception {
        long id = articles.add(ArticleStatus.PUBLISHED, "Markdown 文章", "## 小节\n\n- **第一项**\n- 第二项\n\n"
                + "> 引用\n\n| a | b |\n| --- | --- |\n| 1 | 2 |\n\n<script>alert(1)</script>\n\n[链接](javascript:alert(1))",
                NOTES, MONDAY, JAVA);

        String page = body("/article/" + id);

        assertTrue(page.contains("<h2>小节</h2>\n<ul>\n<li><strong>第一项</strong></li>\n<li>第二项</li>\n</ul>"));
        assertTrue(page.contains("<blockquote>\n<p>引用</p>\n</blockquote>"));
        assertTrue(page.contains("<th>a</th>\n<th>b</th>"));
        assertTrue(page.contains("<p>&lt;script&gt;alert(1)&lt;/script&gt;</p>\n<p><a rel=\"nofollow\" href=\"\">链接</a></p>"));
        assertFalse(page.contains("<script>"));

        assertTrue(body("/").contains("<p class=\"article-item__excerpt\">小节 第一项 第二项 引用 a b 1 2 "
                + "&lt;script&gt;alert(1)&lt;/script&gt; 链接</p>"));
    }

    @Test
    void anythingButAPublishedArticleIsNotFound() throws Exception {
        long draft = articles.add(ArticleStatus.DRAFT, "草稿", "内容", NOTES, MONDAY);
        long offline = articles.add(ArticleStatus.OFFLINE, "下线", "内容", NOTES, MONDAY);

        assertEquals(404, get("GET", "/article/" + draft).statusCode());
        assertEquals(404, get("GET", "/article/" + offline).statusCode());
        HttpResponse<String> missing = get("GET", "/article/999");
        assertEquals(404, missing.statusCode());
        assertTrue(missing.body().contains("没有找到这篇文章"));
        assertFalse(missing.body().contains("草稿"));
    }

    @Test
    void storedTextIsShownAsWrittenInElementsAndInAttributes() throws Exception {
        long id = articles.add(ArticleStatus.PUBLISHED, "\"><script>alert(1)</script>",
                "内容 \"quoted\" 'single' & more", null, MONDAY);

        String article = body("/article/" + id);
        String search = body("/search?q=%22%3E%3Cimg%20src%3Dx%3E");

        assertTrue(article.contains("&quot;&gt;&lt;script&gt;alert(1)&lt;/script&gt;"));
        assertTrue(article.contains("<p>内容 &quot;quoted&quot; 'single' &amp; more</p>"));
        assertTrue(search.contains("value=\"&quot;&gt;&lt;img src=x&gt;\""));
        assertFalse(search.contains("<img src=x>"));
        assertEquals("\"><img src=x>", articles.lastQuery.keyword());
    }

    @Test
    void categoryTagAndSearchNarrowTheList() throws Exception {
        long java = articles.add(ArticleStatus.PUBLISHED, "讲 Java 的文章", "内容", NOTES, MONDAY, JAVA);
        articles.add(ArticleStatus.PUBLISHED, "不带标签", "内容", NOTES, MONDAY);

        assertEquals(2, articlesListed(body(NOTES_PATH)));
        assertEquals(2, articlesListed(body("/category/" + Html.segment("学习笔记"))));
        assertTrue(body(NOTES_PATH).contains("关于学习的文章"));
        assertTrue(body(NOTES_PATH).contains(NOTES_PATH + "\" aria-current=\"page\""));
        assertEquals(1, articlesListed(body("/tag/java")));
        assertTrue(body("/tag/Java").contains("href=\"/article/" + java + "\""));
        assertEquals(1, articlesListed(body("/search?q=Java")));
        assertTrue(body("/search?q=Java").contains("找到 1 篇文章"));
        assertEquals(0, articlesListed(body("/search?q=" + Html.query("没有这个词"))));
        assertEquals(404, get("GET", "/category/nope").statusCode());
        assertEquals(404, get("GET", "/tag/nope").statusCode());
    }

    @Test
    void anAliasWinsOverAnotherEntryOfTheSameName() throws Exception {
        // Each of the two named "日常" comes before the entry aliased "日常", so looking at alias and name
        // together would pick the wrong one.
        categories.add(0, new Category(2, "日常", "daily", ""));
        tags.add(0, new Tag(2, "日常", "daily", ""));
        Category essays = new Category(3, "随笔", "日常", "随手写下的");
        Tag notes = new Tag(3, "随笔", "日常", "");
        categories.add(essays);
        tags.add(notes);
        long entry = articles.add(ArticleStatus.PUBLISHED, "一篇随笔", "内容", essays, MONDAY, notes);

        String category = body("/category/" + Html.segment("日常"));
        String tag = body("/tag/" + Html.segment("日常"));

        assertTrue(category.contains("<h1 class=\"page-heading__title\">随笔</h1>"));
        assertTrue(category.contains("href=\"/article/" + entry + "\""));
        assertTrue(tag.contains("<h1 class=\"page-heading__title\">随笔</h1>"));
        assertTrue(tag.contains("href=\"/article/" + entry + "\""));
        assertTrue(body("/article/" + entry).contains("href=\"/tag/" + Html.segment("日常") + "\">随笔</a>"));
        assertTrue(body("/article/" + entry).contains("href=\"/category/" + Html.segment("日常") + "\">随笔</a>"));
        assertTrue(body("/category/daily").contains("page-heading__title\">日常</h1>"));
        assertTrue(body("/tag/daily").contains("page-heading__title\">日常</h1>"));
        assertEquals(404, get("GET", "/category//").statusCode());
        assertEquals(404, get("GET", "/tag//").statusCode());
    }

    @Test
    void aLongSearchTermIsCutWithoutDividingACharacter() throws Exception {
        String emoji = "😀";
        String tooLong = "a".repeat(99) + emoji + "and more";

        String page = body("/search?q=" + Html.query(tooLong));

        assertEquals("a".repeat(99), articles.lastQuery.keyword());
        assertTrue(page.contains("value=\"" + "a".repeat(99) + "\""));
    }

    @Test
    void searchPaginationKeepsTheTermInAWellFormedLink() throws Exception {
        for (int i = 1; i <= 12; i++) {
            articles.add(ArticleStatus.PUBLISHED, "标题 & 更多 " + i, "内容", NOTES, MONDAY.plusSeconds(i * 60L));
        }

        String page = body("/search?q=" + Html.query("标题 & 更多"));

        assertTrue(page.contains("href=\"/search?q=" + Html.query("标题 & 更多") + "&amp;page=2\""));
        assertFalse(page.contains("&page="));
    }

    @Test
    void aSearchWithoutWordsIsTheHomePage() throws Exception {
        HttpResponse<String> reply = get("GET", "/search?q=+%09");

        assertEquals(302, reply.statusCode());
        assertEquals("/", reply.headers().firstValue("Location").orElse(""));
    }

    @Test
    void paginationKeepsTheFilterAndOffersTheNeighbouringPages() throws Exception {
        for (int i = 1; i <= 25; i++) {
            articles.add(ArticleStatus.PUBLISHED, "第 " + i + " 篇", "内容", NOTES, MONDAY.plusSeconds(i * 60L), JAVA);
        }

        String first = body(NOTES_PATH);
        String second = body(NOTES_PATH + "?page=2");
        String beyond = body("/?page=9");

        assertTrue(first.contains("共 25 篇文章"));
        assertTrue(first.contains("href=\"" + NOTES_PATH + "?page=2\""));
        assertEquals(10, count(second, "class=\"article-item\""));
        assertTrue(second.contains("第 15 篇") && second.contains("第 6 篇"));
        assertFalse(second.contains("第 16 篇") || second.contains("第 5 篇") || second.contains("第 25 篇"));
        assertTrue(second.contains("href=\"" + NOTES_PATH + "?page=1\""));
        assertTrue(second.contains("href=\"" + NOTES_PATH + "?page=3\""));
        assertTrue(second.contains("aria-current=\"page\">2</span>"));
        assertTrue(beyond.contains("这一页没有文章"));
        assertTrue(beyond.contains("href=\"/?page=1\""));
    }

    @Test
    void pageNumbersKeepTheEndsAndTheNeighbours() {
        assertEquals(List.of(1), SitePages.pageNumbers(1, 1));
        assertEquals(List.of(1, 2, 3, 0, 20), SitePages.pageNumbers(1, 20));
        assertEquals(List.of(1, 0, 8, 9, 10, 11, 12, 0, 20), SitePages.pageNumbers(10, 20));
        assertEquals(List.of(1, 0, 18, 19, 20), SitePages.pageNumbers(20, 20));
    }

    @Test
    void pageArgumentsThatAreNotUsableFallBackToTheFirstPage() throws Exception {
        articles.add(ArticleStatus.PUBLISHED, "标题", "内容", NOTES, MONDAY);

        assertEquals(200, get("GET", "/?page=abc").statusCode());
        assertEquals(1, articles.lastQuery.page());
        assertEquals(200, get("GET", "/?page=99999999999").statusCode());
        assertEquals(1, articles.lastQuery.page());
        assertTrue(body(NOTES_PATH + "/").contains("<h1 class=\"page-heading__title\">学习笔记</h1>"));
    }

    @Test
    @Timeout(10)
    void onlyGetAndHeadAreServed() throws Exception {
        articles.add(ArticleStatus.PUBLISHED, "标题", "内容", NOTES, MONDAY);

        HttpResponse<String> post = get("POST", "/");
        HttpResponse<String> head = get("HEAD", "/");
        HttpResponse<String> missing = get("HEAD", "/article/abc");

        assertEquals(405, post.statusCode());
        assertEquals("GET, HEAD", post.headers().firstValue("Allow").orElse(""));
        assertTrue(post.body().contains("不支持这个请求"));
        assertEquals(200, head.statusCode());
        assertEquals("", head.body());
        assertEquals("text/html; charset=utf-8", head.headers().firstValue("Content-Type").orElse(""));
        assertEquals(404, missing.statusCode());
        assertEquals("", missing.body());
    }

    @Test
    @Timeout(10)
    void aBodyThatIsPromisedButNeverSentDoesNotHoldAWorker() throws Exception {
        articles.add(ArticleStatus.PUBLISHED, "标题", "内容", NOTES, MONDAY);
        // One such connection for each worker of this server, and then one more.
        List<Socket> idle = new ArrayList<>();
        for (String declared : List.of("Content-Length: 1000000", "Content-Length: 1000000",
                "Transfer-Encoding: chunked")) {
            Socket socket = new Socket(InetAddress.getLoopbackAddress(), server.port());
            socket.getOutputStream().write(("GET / HTTP/1.1\r\nHost: blog\r\n" + declared + "\r\n\r\n")
                    .getBytes(StandardCharsets.ISO_8859_1));
            socket.getOutputStream().flush();
            idle.add(socket);
        }

        try {
            HttpResponse<String> reply = get("GET", "/");

            assertEquals(200, reply.statusCode());
            assertTrue(reply.body().contains("标题"));
        } finally {
            for (Socket socket : idle) {
                socket.close();
            }
        }
    }

    @Test
    void unknownAddressesAreANotFoundPage() throws Exception {
        for (String path : List.of("/nope", "/article/", "/article/abc", "/article/12x",
                "/article/99999999999999999999", "/static/nothing.css", "/category/")) {
            HttpResponse<String> reply = get("GET", path);

            assertEquals(404, reply.statusCode(), path);
            assertTrue(reply.body().contains("没有找到"), path);
        }
    }

    @Test
    void theStylesheetAndTheIconAreServedWithTheirTypes() throws Exception {
        HttpResponse<String> stylesheet = get("GET", "/static/site.css");

        assertEquals(200, stylesheet.statusCode());
        assertEquals("text/css; charset=utf-8", stylesheet.headers().firstValue("Content-Type").orElse(""));
        assertEquals("public, max-age=300", stylesheet.headers().firstValue("Cache-Control").orElse(""));
        assertTrue(stylesheet.body().contains("--accent"));
        assertEquals("image/svg+xml", get("GET", "/favicon.svg").headers().firstValue("Content-Type").orElse(""));
    }

    @Test
    void everyReplyCarriesTheSafetyHeaders() throws Exception {
        HttpResponse<String> page = get("GET", "/");
        HttpResponse<String> stylesheet = get("GET", "/static/site.css");

        assertEquals(CONTENT_SECURITY_POLICY,
                page.headers().firstValue("Content-Security-Policy").orElse(""));
        assertEquals("nosniff", page.headers().firstValue("X-Content-Type-Options").orElse(""));
        assertEquals("no-cache", page.headers().firstValue("Cache-Control").orElse(""));
        assertEquals(CONTENT_SECURITY_POLICY,
                stylesheet.headers().firstValue("Content-Security-Policy").orElse(""));
        assertTrue(page.body().contains("<html lang=\"zh-CN\">"));
    }

    @Test
    void aFailingReadIsAnErrorPageWithoutTheDetails() throws Exception {
        // The failure is expected here; keep its stack trace out of the test log, for this test only.
        Logger logger = LogManager.getLogManager().getLogger("com.zyproject.site");
        Level before = logger.getLevel();
        logger.setLevel(Level.OFF);
        try {
            articles.failure = new DataAccessException("Database operation failed: search articles",
                    new SQLException("secret details"));

            HttpResponse<String> reply = get("GET", "/");

            assertEquals(500, reply.statusCode());
            assertTrue(reply.body().contains("页面暂时无法显示"));
            assertFalse(reply.body().contains("secret details"));
            assertFalse(reply.body().contains("SQLException"));
            assertFalse(reply.body().contains("回到首页"));
        } finally {
            logger.setLevel(before);
            articles.failure = null;
        }
    }

    private HttpResponse<String> get(String method, String path) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(URI.create(server.url() + path))
                .method(method, HttpRequest.BodyPublishers.noBody()).build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private String body(String path) throws IOException, InterruptedException {
        HttpResponse<String> reply = get("GET", path);
        assertEquals(200, reply.statusCode(), path);
        return reply.body();
    }

    private static int articlesListed(String page) {
        return count(page, "class=\"article-item\"");
    }

    private static int count(String text, String part) {
        return text.split(part, -1).length - 1;
    }
}
