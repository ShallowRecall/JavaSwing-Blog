package com.zyproject.jdbc;

import com.zyproject.TestDatabase;
import com.zyproject.domain.Article;
import com.zyproject.domain.ArticleQuery;
import com.zyproject.domain.ArticleStatus;
import com.zyproject.domain.Category;
import com.zyproject.domain.PageResult;
import com.zyproject.domain.Role;
import com.zyproject.domain.Tag;
import com.zyproject.domain.User;
import com.zyproject.repository.ArticleRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@EnabledIfSystemProperty(named = "blog.it", matches = "true", disabledReason = "Set -Dblog.it=true to run database integration tests; Docker is required")
class JdbcArticleRepositoryIT {
    private final ArticleRepository articles = TestDatabase.articles();

    @Test
    void savedArticleIsReadBackWithItsAuthorCategoryAndTags() {
        User author = TestDatabase.newUser(Role.AUTHOR);
        Category category = TestDatabase.categories().findAll().get(0);
        Set<Tag> tags = new HashSet<>(TestDatabase.tags().findAll());

        Article saved = save(author, "第一篇文章 🌍", "正文 with an emoji 🌍 and café", ArticleStatus.DRAFT,
                category, tags);
        Article loaded = articles.findById(saved.id()).orElseThrow();

        assertTrue(saved.id() > 0);
        assertEquals(saved, loaded);
        assertEquals(author.id(), loaded.authorId());
        assertEquals(author.username(), loaded.authorName());
        assertEquals("第一篇文章 🌍", loaded.title());
        assertEquals("正文 with an emoji 🌍 and café", loaded.content());
        assertEquals(ArticleStatus.DRAFT, loaded.status());
        assertEquals(category, loaded.category());
        assertEquals(tags, loaded.tags());
        assertNotNull(loaded.createdAt());
        assertNotNull(loaded.updatedAt());
    }

    @Test
    void updateReplacesTheTagsAndKeepsTheAuthor() {
        User author = TestDatabase.newUser(Role.AUTHOR);
        User intruder = TestDatabase.newUser(Role.AUTHOR);
        List<Tag> tags = TestDatabase.tags().findAll();
        Category category = TestDatabase.categories().findAll().get(0);
        Article saved = save(author, "Before", "Original body", ArticleStatus.DRAFT, category,
                Set.of(tags.get(0)));

        boolean updated = articles.update(new Article(saved.id(), intruder.id(), intruder.username(), "After",
                "Rewritten body", ArticleStatus.OFFLINE, null, Set.of(tags.get(1)), saved.createdAt(),
                saved.updatedAt()));
        Article loaded = articles.findById(saved.id()).orElseThrow();

        assertTrue(updated);
        assertEquals("After", loaded.title());
        assertEquals("Rewritten body", loaded.content());
        assertEquals(ArticleStatus.OFFLINE, loaded.status());
        assertNull(loaded.category());
        assertEquals(Set.of(tags.get(1)), loaded.tags());
        assertEquals(author.id(), loaded.authorId());
        assertEquals(author.username(), loaded.authorName());
        assertEquals(saved.createdAt(), loaded.createdAt());
    }

    @Test
    void updateCanRemoveEveryTag() {
        User author = TestDatabase.newUser(Role.AUTHOR);
        Set<Tag> tags = new HashSet<>(TestDatabase.tags().findAll());
        Article saved = save(author, "Tagged", "Body", ArticleStatus.DRAFT, null, tags);

        assertTrue(articles.update(new Article(saved.id(), author.id(), author.username(), "Untagged", "Body",
                ArticleStatus.DRAFT, null, Set.of(), saved.createdAt(), saved.updatedAt())));

        assertEquals(Set.of(), articles.findById(saved.id()).orElseThrow().tags());
    }

    @Test
    void updateAndStatusChangeReportUnknownArticles() {
        User author = TestDatabase.newUser(Role.AUTHOR);

        assertFalse(articles.update(new Article(-1L, author.id(), "Missing", "Missing", ArticleStatus.DRAFT,
                null, Set.of(), null, null)));
        assertFalse(articles.updateStatus(-1L, ArticleStatus.DRAFT, ArticleStatus.PUBLISHED));
    }

    @Test
    void updateStatusOnlyChangesTheStatus() {
        User author = TestDatabase.newUser(Role.AUTHOR);
        Set<Tag> tags = new HashSet<>(TestDatabase.tags().findAll());
        Article saved = save(author, "Status changes", "Body", ArticleStatus.DRAFT, null, tags);

        assertTrue(articles.updateStatus(saved.id(), ArticleStatus.DRAFT, ArticleStatus.PUBLISHED));

        Article published = articles.findById(saved.id()).orElseThrow();
        assertEquals(ArticleStatus.PUBLISHED, published.status());
        assertEquals(saved.title(), published.title());
        assertEquals(saved.content(), published.content());
        assertEquals(saved.tags(), published.tags());
        assertEquals(saved.authorId(), published.authorId());
        assertEquals(saved.createdAt(), published.createdAt());
    }

    @Test
    void updateStatusRefusesAnArticleThatLeftTheExpectedStatus() {
        Article saved = save(TestDatabase.newUser(Role.AUTHOR), "Guarded transition", "Body", ArticleStatus.DRAFT,
                null, Set.of());

        assertFalse(articles.updateStatus(saved.id(), ArticleStatus.PUBLISHED, ArticleStatus.OFFLINE));

        assertEquals(ArticleStatus.DRAFT, articles.findById(saved.id()).orElseThrow().status());
    }

    @Test
    void searchReturnsEachTaggedArticleExactlyOnceAcrossPages() {
        User author = TestDatabase.newUser(Role.AUTHOR);
        Set<Tag> tags = new HashSet<>(TestDatabase.tags().findAll());
        List<Article> created = new ArrayList<>();
        for (int index = 1; index <= 7; index++) {
            created.add(save(author, "Paged article " + index, "Body " + index, ArticleStatus.PUBLISHED,
                    null, tags));
        }
        List<Long> newestFirst = created.stream().map(Article::id).sorted(Comparator.reverseOrder()).toList();

        PageResult<Article> firstPage = search(author, "", null, null, 1, 5);
        PageResult<Article> secondPage = search(author, "", null, null, 2, 5);
        PageResult<Article> thirdPage = search(author, "", null, null, 3, 5);

        assertEquals(newestFirst.subList(0, 5), ids(firstPage));
        assertEquals(newestFirst.subList(5, 7), ids(secondPage));
        assertEquals(List.of(), thirdPage.items());
        assertEquals(7, firstPage.total());
        assertEquals(7, secondPage.total());
        assertEquals(7, thirdPage.total());
        assertEquals(1, firstPage.page());
        assertEquals(5, firstPage.pageSize());
        assertEquals(2, secondPage.page());
        Set<Long> listedIds = new HashSet<>();
        for (Article article : Stream.concat(firstPage.items().stream(), secondPage.items().stream()).toList()) {
            assertTrue(listedIds.add(article.id()));
            assertTrue(article.tags().size() >= 2);
        }
        assertEquals(7, listedIds.size());
    }

    @Test
    void keywordSearchTreatsTypedWildcardsAsLiteralCharacters() {
        User author = TestDatabase.newUser(Role.AUTHOR);
        Article inTitle = save(author, "Progress 100%_done checklist", "Plain body");
        Article inContent = save(author, "Plain title", "The build is 100%_done according to the log");
        Article percentOnly = save(author, "Discount 50% off today", "Plain body");
        Article underscoreOnly = save(author, "snake_case_title", "Plain body");
        save(author, "Progress 100xxdone checklist", "Plain body");

        assertSearchResult(search(author, "%_", null, null), inTitle, inContent);
        assertSearchResult(search(author, "%", null, null), inTitle, inContent, percentOnly);
        assertSearchResult(search(author, "_", null, null), inTitle, inContent, underscoreOnly);
        assertSearchResult(search(author, "nothing matches this", null, null));
    }

    @Test
    void keywordSearchIgnoresCaseAndLooksAtTheTitleOrTheContent() {
        User author = TestDatabase.newUser(Role.AUTHOR);
        Article inTitle = save(author, "Hibernate ORM Notes", "Plain body");
        Article inContent = save(author, "Plain title", "Written with HIBERNATE and JPA");
        save(author, "Unrelated title", "Unrelated body");

        assertSearchResult(search(author, "hibernate", null, null), inTitle, inContent);
        assertSearchResult(search(author, "HIBERNATE orm", null, null), inTitle);
        assertSearchResult(search(author, "and jpa", null, null), inContent);
    }

    @Test
    void searchFiltersByTagNameAndByTagAlias() {
        User author = TestDatabase.newUser(Role.AUTHOR);
        Tag javaTag = tagNamed("Java");
        Tag lifeTag = tagNamed("生活");
        Article both = save(author, "Tagged twice", ArticleStatus.PUBLISHED, Set.of(javaTag, lifeTag));
        Article javaOnly = save(author, "Only Java", ArticleStatus.PUBLISHED, Set.of(javaTag));
        save(author, "Untagged", ArticleStatus.PUBLISHED, Set.of());

        assertSearchResult(search(author, "", "生活", null), both);
        assertSearchResult(search(author, "", "life", null), both);
        assertSearchResult(search(author, "", "Java", null), both, javaOnly);
        assertSearchResult(search(author, "", "java", null), both, javaOnly);
        assertSearchResult(search(author, "", "no such tag", null));
    }

    @Test
    void searchFiltersByStatus() {
        User author = TestDatabase.newUser(Role.AUTHOR);
        Article draft = save(author, "Status draft", ArticleStatus.DRAFT, Set.of());
        Article pending = save(author, "Status pending", ArticleStatus.PENDING_REVIEW, Set.of());
        Article published = save(author, "Status published", ArticleStatus.PUBLISHED, Set.of());
        Article offline = save(author, "Status offline", ArticleStatus.OFFLINE, Set.of());

        assertSearchResult(search(author, "", null, ArticleStatus.DRAFT), draft);
        assertSearchResult(search(author, "", null, ArticleStatus.PENDING_REVIEW), pending);
        assertSearchResult(search(author, "", null, ArticleStatus.PUBLISHED), published);
        assertSearchResult(search(author, "", null, ArticleStatus.OFFLINE), offline);
        assertSearchResult(search(author, "", null, null), draft, pending, published, offline);
    }

    @Test
    void searchOnlyReturnsArticlesOfTheRequestedAuthor() {
        User alice = TestDatabase.newUser(Role.AUTHOR);
        User bob = TestDatabase.newUser(Role.AUTHOR);
        Article byAlice = save(alice, "Written by Alice", ArticleStatus.PUBLISHED, Set.of());
        Article byBob = save(bob, "Written by Bob", ArticleStatus.PUBLISHED, Set.of());

        assertSearchResult(search(alice, "", null, null), byAlice);
        assertSearchResult(search(bob, "", null, null), byBob);
    }

    private static Article save(User author, String title, String content) {
        return save(author, title, content, ArticleStatus.PUBLISHED, null, Set.of());
    }

    private static Article save(User author, String title, ArticleStatus status, Set<Tag> tags) {
        return save(author, title, "Plain body of the article", status, null, tags);
    }

    private static Article save(User author, String title, String content, ArticleStatus status,
                                Category category, Set<Tag> tags) {
        return TestDatabase.articles().save(new Article(0, author.id(), title, content, status, category, tags,
                null, null));
    }

    private static PageResult<Article> search(User author, String keyword, String tag, ArticleStatus status) {
        return search(author, keyword, tag, status, 1, 20);
    }

    private static PageResult<Article> search(User author, String keyword, String tag, ArticleStatus status,
                                              int page, int pageSize) {
        return TestDatabase.articles().search(new ArticleQuery(keyword, author.id(), null, tag, status, page,
                pageSize, "created_at", true));
    }

    private static Tag tagNamed(String name) {
        return TestDatabase.tags().findAll().stream().filter(tag -> tag.name().equals(name)).findFirst()
                .orElseThrow();
    }

    private static List<Long> ids(PageResult<Article> result) {
        return result.items().stream().map(Article::id).toList();
    }

    private static void assertSearchResult(PageResult<Article> result, Article... expected) {
        Set<Long> expectedIds = Arrays.stream(expected).map(Article::id).collect(Collectors.toSet());
        assertEquals(expectedIds, new HashSet<>(ids(result)));
        assertEquals(expectedIds.size(), result.total());
    }
}
