package com.zyproject.site;

import com.zyproject.TestDatabase;
import com.zyproject.domain.Article;
import com.zyproject.domain.ArticleStatus;
import com.zyproject.domain.Category;
import com.zyproject.domain.ReviewDecision;
import com.zyproject.domain.Role;
import com.zyproject.domain.Tag;
import com.zyproject.domain.User;
import com.zyproject.jdbc.JdbcArticleRepository;
import com.zyproject.jdbc.JdbcCategoryRepository;
import com.zyproject.jdbc.JdbcCommentRepository;
import com.zyproject.jdbc.JdbcLikeRepository;
import com.zyproject.jdbc.JdbcLimitRepository;
import com.zyproject.jdbc.JdbcReviewEventRepository;
import com.zyproject.jdbc.JdbcSessionRepository;
import com.zyproject.jdbc.JdbcTagRepository;
import com.zyproject.jdbc.JdbcUserRepository;
import com.zyproject.jdbc.StoredTimes;
import com.zyproject.repository.ArticleRepository;
import com.zyproject.service.ArticleService;
import com.zyproject.service.CommentService;
import com.zyproject.service.LikeService;
import com.zyproject.service.ModerationService;
import com.zyproject.service.TaxonomyService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import javax.sql.DataSource;
import java.net.URI;
import java.time.Instant;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The site on top of the real repositories, from the rows they store to the page a browser receives. */
@EnabledIfSystemProperty(named = "blog.it", matches = "true", disabledReason = "Set -Dblog.it=true to run database integration tests; Docker is required")
class SiteIT {
    @Test
    void theSiteShowsWhatTheRepositoriesStore() throws Exception {
        DataSource dataSource = TestDatabase.dataSource();
        User author = TestDatabase.newUser(Role.AUTHOR);
        Category category = TestDatabase.categories().findAll().get(0);
        Tag tag = TestDatabase.tags().findAll().get(0);
        Article article = TestDatabase.articles().save(new Article(0, author.id(), "集成测试文章 <b>",
                "第一段\n\n    select 1;\n\n第二段 & 结尾", ArticleStatus.PUBLISHED, category, Set.of(tag), null, null));
        new CommentService(TestDatabase.comments()).add(author, article.id(), "一条评论 & 一个符号");
        new LikeService(TestDatabase.likes()).like(author, article.id());

        SiteConfig config = new SiteConfig("127.0.0.1", 0, "博客", "简介");
        SiteHandler handler = handler(dataSource, config);
        try (SiteServer server = SiteServer.start(config, 2, handler)) {
            HttpClient client = HttpClient.newHttpClient();
            String home = get(client, server, "/");
            String page = get(client, server, "/article/" + article.id());

            assertTrue(home.contains("href=\"/article/" + article.id() + "\">集成测试文章 &lt;b&gt;</a>"));
            assertTrue(home.contains("href=\"/tag/" + Html.segment(tag.alias()) + "\">" + Html.esc(tag.name())
                    + "</a>"));
            assertTrue(page.contains("<p>第一段</p>\n<pre><code>select 1;\n</code></pre>\n<p>第二段 &amp; 结尾</p>\n"));
            assertTrue(page.contains(author.username()));
            assertTrue(page.contains("一条评论 &amp; 一个符号"));
            assertTrue(page.contains("1 人喜欢"));
            assertTrue(get(client, server, "/category/" + Html.segment(category.alias()))
                    .contains("href=\"/article/" + article.id() + "\""));
            assertTrue(get(client, server, "/tag/" + Html.segment(tag.alias()))
                    .contains("href=\"/article/" + article.id() + "\""));

            assertTrue(TestDatabase.articles().updateStatus(article.id(), ArticleStatus.PUBLISHED,
                    ArticleStatus.OFFLINE));
            HttpResponse<String> offline = reply(client, server, "/article/" + article.id());

            assertEquals(404, offline.statusCode());
            assertFalse(get(client, server, "/").contains("集成测试文章"));
        }
    }

    @Test
    void aReaderSignsUpCommentsLikesAndSignsInAgainThroughTheRealRepositories() throws Exception {
        DataSource dataSource = TestDatabase.dataSource();
        User author = TestDatabase.newUser(Role.AUTHOR);
        Category category = TestDatabase.categories().findAll().get(0);
        Article article = TestDatabase.articles().save(new Article(0, author.id(), "读者来看的文章 <b>", "正文",
                ArticleStatus.PUBLISHED, category, Set.of(), null, null));
        SiteConfig config = new SiteConfig("127.0.0.1", 0, "博客", "简介");
        SiteHandler handler = handler(dataSource, config);
        try (SiteServer server = SiteServer.start(config, 2, handler)) {
            Browser browser = new Browser().visits(server);

            HttpResponse<String> made = browser.signUp("reader.one", TestDatabase.PASSWORD, TestDatabase.PASSWORD);

            assertEquals(303, made.statusCode(), made.body());
            String first = browser.session();
            assertNotNull(first);
            assertEquals(Role.READER, TestDatabase.users().findByUsername("reader.one").orElseThrow().roles()
                    .iterator().next());
            assertTrue(browser.body("/").contains("<span class=\"account__name\">reader.one</span>"));

            String page = browser.body("/article/" + article.id());
            String csrf = Browser.secretOf(page);
            HttpResponse<String> comment = browser.post("/article/" + article.id() + "/comments", "csrf", csrf,
                    "content", "通过网站写的评论 & 更多");

            assertEquals(303, comment.statusCode(), comment.body());
            assertEquals(1, new CommentService(TestDatabase.comments()).list(article.id()).size());
            assertTrue(browser.body("/article/" + article.id())
                    .contains("<p class=\"comment__content\">通过网站写的评论 &amp; 更多</p>"));

            HttpResponse<String> liked = browser.post("/article/" + article.id() + "/like", "csrf", csrf);

            assertEquals(303, liked.statusCode());
            assertEquals(1, TestDatabase.likes().count(article.id()));
            assertTrue(browser.body("/article/" + article.id()).contains("aria-pressed=\"true\""));

            HttpResponse<String> out = browser.post("/logout", "csrf", csrf);

            assertEquals(303, out.statusCode());
            assertTrue(browser.body("/").contains("class=\"account__in\" href=\"/login\">登录"));
            HttpResponse<String> in = browser.post("/login", "csrf", browser.formSecret(), "username", "reader.one",
                    "password", TestDatabase.PASSWORD);
            assertEquals(303, in.statusCode(), in.body());
            assertNotEquals(first, browser.session());
            assertTrue(browser.body("/").contains("<span class=\"account__name\">reader.one</span>"));

            browser.session(null);
            HttpResponse<String> again = browser.post("/register", "csrf", browser.formSecret(), "username",
                    "READER.ONE", "password", TestDatabase.PASSWORD, "confirm", TestDatabase.PASSWORD);

            // Names differ only by case for the database, so this is the same name.
            assertEquals(400, again.statusCode());
            assertTrue(again.body().contains("这个用户名已经被用了"));
        }
    }

    @Test
    void theSiteOrdersAndLinksArticlesByTheTimeTheyWerePublished() throws Exception {
        DataSource dataSource = TestDatabase.dataSource();
        User author = TestDatabase.newUser(Role.AUTHOR);
        User admin = TestDatabase.newUser(Role.ADMIN);
        ArticleRepository store = TestDatabase.articles();
        ArticleService articles = new ArticleService(store);
        ModerationService moderation = new ModerationService(store, TestDatabase.reviewEvents());
        Category category = TestDatabase.categories().findAll().get(0);
        // Both titles share a word no other article has, so that a search lists exactly these two.
        Article first = approved(articles, moderation, author, admin, "先发布的次序样本文章", category);
        Article second = approved(articles, moderation, author, admin, "后发布的次序样本文章", category);
        // Two days in a week no other test publishes in, so that nothing else lies between the two. The first
        // article was edited a day after the second was approved.
        Instant firstDay = Instant.parse("2001-02-05T08:00:00Z");
        Instant secondDay = firstDay.plusSeconds(86_400);
        StoredTimes.articleCreatedAt(first.id(), firstDay.minusSeconds(3_600));
        StoredTimes.lastEventCreatedAt(first.id(), firstDay);
        StoredTimes.articleUpdatedAt(first.id(), secondDay.plusSeconds(7_200));
        StoredTimes.articleCreatedAt(second.id(), secondDay.minusSeconds(3_600));
        StoredTimes.lastEventCreatedAt(second.id(), secondDay);
        StoredTimes.articleUpdatedAt(second.id(), secondDay.plusSeconds(60));

        SiteConfig config = new SiteConfig("127.0.0.1", 0, "博客", "简介");
        SiteHandler handler = handler(dataSource, config);
        try (SiteServer server = SiteServer.start(config, 2, handler)) {
            HttpClient client = HttpClient.newHttpClient();

            String home = get(client, server, "/search?q=" + Html.query("次序样本"));

            assertTrue(home.indexOf("后发布的次序样本文章") < home.indexOf("先发布的次序样本文章"), home);
            String page = get(client, server, "/article/" + first.id());
            assertTrue(page.contains("发布于 " + Html.date(firstDay)));
            assertTrue(page.contains("更新于 " + Html.date(secondDay.plusSeconds(7_200))));
            assertTrue(page.contains("href=\"/article/" + second.id() + "\" rel=\"next\">"));
            String next = get(client, server, "/article/" + second.id());
            assertTrue(next.contains("href=\"/article/" + first.id() + "\" rel=\"prev\">"));
            assertFalse(next.contains("更新于"));
            // The feed opens with the article the home page opens with, each linked by the address the browser used.
            String landing = get(client, server, "/");
            String feed = get(client, server, "/feed.xml");
            String firstListed = "<h2 class=\"article-item__title\"><a href=\"/article/(\\d+)\">";
            String firstFed = "(?s).*?<item>\\s*<title>[^<]*</title>\\s*<link>([^<]*)</link>.*";
            Matcher listed = Pattern.compile(firstListed).matcher(landing);
            assertTrue(listed.find(), landing);
            assertEquals("http://127.0.0.1:" + server.port() + "/article/" + listed.group(1),
                    feed.replaceFirst(firstFed, "$1"));
        }
    }

    @Test
    void aRestartKeepsWhoIsSignedInAndHowOftenAnAddressHasSignedUp() throws Exception {
        DataSource dataSource = TestDatabase.dataSource();
        User reader = TestDatabase.newUser(Role.READER);
        // An address of its own, because every other test of the site comes from the same one.
        Browser signedIn = new Browser();
        Browser stranger = new Browser();
        signedIn.forwardedFor = stranger.forwardedFor = "198.51.100.77";
        SiteConfig config = new SiteConfig("127.0.0.1", 0, "博客", "简介", true);
        SiteServer first = SiteServer.start(config, 2, handler(dataSource, config));
        String token;
        try {
            signedIn.visits(first);
            stranger.visits(first);
            signedIn.get("/login");
            assertEquals(303, signedIn.post("/login", "csrf", signedIn.formSecret(), "username", reader.username(),
                    "password", TestDatabase.PASSWORD).statusCode());
            token = signedIn.session();
            assertNotNull(token);
            for (int i = 1; i <= 3; i++) {
                assertEquals(303, signUp(stranger, "again" + i).statusCode());
            }
            assertEquals(1, sessionsKept(Tokens.hash(token)));
        } finally {
            first.close();
        }

        try (SiteServer second = SiteServer.start(config, 2, handler(dataSource, config))) {
            signedIn.visits(second);
            stranger.visits(second);

            assertTrue(signedIn.body("/").contains("<span class=\"account__name\">" + reader.username() + "</span>"));
            assertEquals(303, signUp(stranger, "again4").statusCode());
            assertEquals(303, signUp(stranger, "again5").statusCode());
            assertEquals(429, signUp(stranger, "again6").statusCode());
            assertTrue(TestDatabase.users().findByUsername("again5").isPresent());
            assertFalse(TestDatabase.users().findByUsername("again6").isPresent());

            assertEquals(303, signedIn.post("/logout", "csrf", Browser.secretOf(signedIn.body("/"))).statusCode());
            assertEquals(0, sessionsKept(Tokens.hash(token)));
            // A copy of the cookie kept from before is worth nothing now.
            signedIn.session(token);
            assertTrue(signedIn.body("/").contains("class=\"account__in\" href=\"/login\">登录"));
        }
    }

    /** An article written, submitted, and approved the way the desktop client does it. */
    private static Article approved(ArticleService articles, ModerationService moderation, User author, User admin,
                                    String title, Category category) {
        Article draft = articles.save(author, new Article(0, author.id(), title, "正文", ArticleStatus.DRAFT,
                category, Set.of(), null, null));
        articles.submitForReview(author, draft.id());
        return moderation.review(admin, draft.id(), ReviewDecision.APPROVED, "可以发布");
    }

    /** The site over the real repositories, the way SiteApplication wires it. */
    private static SiteHandler handler(DataSource dataSource, SiteConfig config) {
        return SiteWiring.handler(config, new ArticleService(new JdbcArticleRepository(dataSource)),
                new CommentService(new JdbcCommentRepository(dataSource)),
                new LikeService(new JdbcLikeRepository(dataSource)),
                new TaxonomyService(new JdbcCategoryRepository(dataSource), new JdbcTagRepository(dataSource)),
                new JdbcReviewEventRepository(dataSource), new JdbcUserRepository(dataSource),
                new JdbcSessionRepository(dataSource), new JdbcLimitRepository(dataSource), Instant::now);
    }

    private static HttpResponse<String> signUp(Browser browser, String username) throws Exception {
        return browser.signUp(username, TestDatabase.PASSWORD, TestDatabase.PASSWORD);
    }

    /** How many sessions the table keeps under the hash of a token. */
    private static int sessionsKept(String tokenHash) throws SQLException {
        try (Connection connection = TestDatabase.dataSource().getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "select count(*) from site_sessions where token_hash=?")) {
            statement.setString(1, tokenHash);
            try (ResultSet rs = statement.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    private static String get(HttpClient client, SiteServer server, String path) throws Exception {
        HttpResponse<String> reply = reply(client, server, path);
        assertEquals(200, reply.statusCode(), path);
        return reply.body();
    }

    private static HttpResponse<String> reply(HttpClient client, SiteServer server, String path) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create(server.url() + path)).GET().build(),
                HttpResponse.BodyHandlers.ofString());
    }
}
