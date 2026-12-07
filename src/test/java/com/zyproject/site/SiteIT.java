package com.zyproject.site;

import com.zyproject.TestDatabase;
import com.zyproject.domain.Article;
import com.zyproject.domain.ArticleStatus;
import com.zyproject.domain.Category;
import com.zyproject.domain.Role;
import com.zyproject.domain.Tag;
import com.zyproject.domain.User;
import com.zyproject.jdbc.JdbcArticleRepository;
import com.zyproject.jdbc.JdbcCategoryRepository;
import com.zyproject.jdbc.JdbcCommentRepository;
import com.zyproject.jdbc.JdbcLikeRepository;
import com.zyproject.jdbc.JdbcTagRepository;
import com.zyproject.service.ArticleService;
import com.zyproject.service.CommentService;
import com.zyproject.service.LikeService;
import com.zyproject.service.TaxonomyService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import javax.sql.DataSource;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
        SitePages pages = new SitePages(config, new ArticleService(new JdbcArticleRepository(dataSource)),
                new CommentService(new JdbcCommentRepository(dataSource)),
                new LikeService(new JdbcLikeRepository(dataSource)),
                new TaxonomyService(new JdbcCategoryRepository(dataSource), new JdbcTagRepository(dataSource)));
        try (SiteServer server = SiteServer.start(config, 2, new SiteHandler(pages, Assets.load()))) {
            HttpClient client = HttpClient.newHttpClient();
            String home = get(client, server, "/");
            String page = get(client, server, "/article/" + article.id());

            assertTrue(home.contains("href=\"/article/" + article.id() + "\">集成测试文章 &lt;b&gt;</a>"));
            assertTrue(home.contains("href=\"/tag/" + Html.segment(tag.alias()) + "\">" + Html.esc(tag.name())
                    + "</a>"));
            assertTrue(page.contains("<p>第一段</p><pre><code>select 1;</code></pre><p>第二段 &amp; 结尾</p>"));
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
