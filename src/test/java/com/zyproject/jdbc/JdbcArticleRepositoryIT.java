package com.zyproject.jdbc;

import com.zyproject.TestDatabase;
import com.zyproject.domain.Article;
import com.zyproject.domain.ArticleQuery;
import com.zyproject.domain.ArticleStatus;
import com.zyproject.domain.Category;
import com.zyproject.domain.PageResult;
import com.zyproject.domain.ReviewDecision;
import com.zyproject.domain.ReviewEvent;
import com.zyproject.domain.Role;
import com.zyproject.domain.Tag;
import com.zyproject.domain.User;
import com.zyproject.repository.ArticleRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.time.Instant;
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
    /**
     * A week long past. Every article the tests leave to the clock gets a later time, so articles published on one
     * of these days are neighbours only of those published on the same days: a test that asks for a neighbour
     * therefore uses days on which no other test publishes.
     */
    private static final Instant MONDAY = Instant.parse("2020-01-06T00:00:00Z");
    private static final Instant TUESDAY = MONDAY.plusSeconds(86_400);
    private static final Instant WEDNESDAY = TUESDAY.plusSeconds(86_400);
    private static final Instant THURSDAY = WEDNESDAY.plusSeconds(86_400);
    private static final Instant FRIDAY = THURSDAY.plusSeconds(86_400);
    private static final Instant SATURDAY = FRIDAY.plusSeconds(86_400);
    private static final Instant SUNDAY = SATURDAY.plusSeconds(86_400);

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

    @Test
    void publishedArticlesAreOrderedByTheTimeOfTheirFirstApproval() {
        User author = TestDatabase.newUser(Role.AUTHOR);
        User admin = TestDatabase.newUser(Role.ADMIN);
        Article writtenFirst = pendingArticle(author);
        Article writtenSecond = pendingArticle(author);
        Article approvedFirst = approvedAt(admin, writtenSecond, MONDAY);
        Article approvedSecond = approvedAt(admin, writtenFirst, TUESDAY);

        assertEquals(List.of(approvedSecond.id(), approvedFirst.id()), published(author, "published", true));
        assertEquals(List.of(approvedFirst.id(), approvedSecond.id()), published(author, "published", false));
        // By the time they were created, which used to decide, they come the other way round.
        assertEquals(List.of(writtenSecond.id(), writtenFirst.id()), published(author, "created_at", true));
    }

    @Test
    void anArticleIsPublishedWhenItIsApprovedNotWhenItIsSubmittedOrRejected() {
        User author = TestDatabase.newUser(Role.AUTHOR);
        User admin = TestDatabase.newUser(Role.ADMIN);
        Article draft = save(author, "Waiting for a review", "Body", ArticleStatus.DRAFT, null,
                Set.of(tagNamed("Java")));
        Article approvedOnce = pendingArticle(author);
        reviewedAt(admin, draft, ReviewDecision.SUBMITTED, "", ArticleStatus.DRAFT, ArticleStatus.PENDING_REVIEW,
                MONDAY);
        reviewedAt(admin, draft, ReviewDecision.REJECTED, "Needs work", ArticleStatus.PENDING_REVIEW,
                ArticleStatus.DRAFT, TUESDAY);
        assertTrue(TestDatabase.articles().updateStatus(draft.id(), ArticleStatus.DRAFT,
                ArticleStatus.PENDING_REVIEW));
        Article approvedOnSecondReview = reviewedAt(admin, draft, ReviewDecision.APPROVED, "Better",
                ArticleStatus.PENDING_REVIEW, ArticleStatus.PUBLISHED, WEDNESDAY);
        Article approvedOnFirstReview = approvedAt(admin, approvedOnce, TUESDAY);

        // Only the approval counts: had its submission or rejection counted, it would be the older one.
        assertEquals(List.of(approvedOnSecondReview.id(), approvedOnFirstReview.id()),
                published(author, "published", true));
    }

    @Test
    void editingAPublishedArticleDoesNotMoveIt() {
        User author = TestDatabase.newUser(Role.AUTHOR);
        User admin = TestDatabase.newUser(Role.ADMIN);
        Article approvedEarlier = approvedAt(admin, pendingArticle(author), MONDAY);
        Article approvedLater = approvedAt(admin, pendingArticle(author), TUESDAY);
        assertTrue(articles.update(new Article(approvedEarlier.id(), approvedEarlier.authorId(),
                approvedEarlier.authorName(), "Corrected title", "The body without the typo", ArticleStatus.PUBLISHED,
                null, approvedEarlier.tags(), approvedEarlier.createdAt(), approvedEarlier.updatedAt())));
        // The correction is the latest change made to either article.
        StoredTimes.articleUpdatedAt(approvedLater.id(), TUESDAY);
        StoredTimes.articleUpdatedAt(approvedEarlier.id(), WEDNESDAY);

        assertEquals(List.of(approvedEarlier.id(), approvedLater.id()), published(author, "updated_at", true));
        assertEquals(List.of(approvedLater.id(), approvedEarlier.id()), published(author, "published", true));
    }

    @Test
    void anArticleThatWasNeverApprovedIsOrderedByTheTimeItWasCreated() {
        User author = TestDatabase.newUser(Role.AUTHOR);
        User admin = TestDatabase.newUser(Role.ADMIN);
        Article insertedBefore = insertedPublishedAt(author, MONDAY);
        Article approved = approvedAt(admin, pendingArticle(author), TUESDAY);
        Article insertedAfter = insertedPublishedAt(author, WEDNESDAY);

        assertEquals(List.of(insertedAfter.id(), approved.id(), insertedBefore.id()),
                published(author, "published", true));
    }

    @Test
    void anArticleApprovedAgainKeepsItsPlaceInTheOrder() {
        User author = TestDatabase.newUser(Role.AUTHOR);
        User admin = TestDatabase.newUser(Role.ADMIN);
        Article approvedFirst = pendingArticle(author);
        Article approvedSecond = pendingArticle(author);
        approvedAt(admin, approvedFirst, MONDAY);
        approvedAt(admin, approvedSecond, TUESDAY);
        takeOffline(admin, approvedFirst);
        resubmit(approvedFirst);
        Article approvedAgain = approvedAt(admin, approvedFirst, WEDNESDAY);

        assertEquals(List.of(approvedSecond.id(), approvedAgain.id()), published(author, "published", true));
    }

    @Test
    void neighboursAreThePublishedArticlesAroundOneInTheOrderOfPublishing() {
        User author = TestDatabase.newUser(Role.AUTHOR);
        User admin = TestDatabase.newUser(Role.ADMIN);
        Article writtenFirst = pendingArticle(author);
        Article writtenSecond = pendingArticle(author);
        Article oldest = approvedAt(admin, writtenSecond, THURSDAY);
        Article middle = insertedPublishedAt(author, FRIDAY);
        Article newest = approvedAt(admin, writtenFirst, SATURDAY);

        assertEquals(List.of(newest.id(), middle.id(), oldest.id()), published(author, "published", true));
        // By the time they were created, which the order does not follow, the inserted one comes last.
        assertEquals(List.of(writtenSecond.id(), writtenFirst.id(), middle.id()),
                published(author, "created_at", true));
        assertEquals(newest, articles.findNeighbour(middle.id(), true).orElseThrow());
        assertEquals(oldest, articles.findNeighbour(middle.id(), false).orElseThrow());
        assertEquals(middle, articles.findNeighbour(oldest.id(), true).orElseThrow());
        assertEquals(middle, articles.findNeighbour(newest.id(), false).orElseThrow());
    }

    @Test
    void articlesPublishedInTheSameSecondAreOrderedByIdAndSoAreTheirNeighbours() {
        User author = TestDatabase.newUser(Role.AUTHOR);
        User admin = TestDatabase.newUser(Role.ADMIN);
        Article approvedFirst = approvedAt(admin, pendingArticle(author), SUNDAY);
        Article approvedSecond = approvedAt(admin, pendingArticle(author), SUNDAY);

        assertEquals(List.of(approvedSecond.id(), approvedFirst.id()), published(author, "published", true));
        assertEquals(List.of(approvedFirst.id(), approvedSecond.id()), published(author, "published", false));
        assertEquals(approvedFirst, articles.findNeighbour(approvedSecond.id(), false).orElseThrow());
        assertEquals(approvedSecond, articles.findNeighbour(approvedFirst.id(), true).orElseThrow());
    }

    @Test
    void everyNeighbourIsTheAdjacentArticleOfTheListingAndTheEndsHaveNone() {
        List<Article> oldestFirst = listedOldestFirst();

        assertTrue(articles.findNeighbour(oldestFirst.get(0).id(), false).isEmpty());
        for (int position = 1; position < oldestFirst.size(); position++) {
            assertEquals(oldestFirst.get(position - 1),
                    articles.findNeighbour(oldestFirst.get(position).id(), false).orElseThrow());
            assertEquals(oldestFirst.get(position),
                    articles.findNeighbour(oldestFirst.get(position - 1).id(), true).orElseThrow());
        }

        assertTrue(articles.findNeighbour(listedNewestFirst().get(0).id(), true).isEmpty());
    }

    @Test
    void anArticleThatIsNotPublishedHasNoNeighbourAndIsSkippedByTheOthers() {
        User author = TestDatabase.newUser(Role.AUTHOR);
        User admin = TestDatabase.newUser(Role.ADMIN);
        Article older = approve(admin, pendingArticle(author));
        Article takenOffline = approve(admin, pendingArticle(author));
        Article newer = approve(admin, pendingArticle(author));
        takeOffline(admin, takenOffline);
        Article draft = save(author, "Still a draft", "Body", ArticleStatus.DRAFT, null, Set.of());
        Article pending = pendingArticle(author);

        assertTrue(articles.findNeighbour(takenOffline.id(), true).isEmpty());
        assertTrue(articles.findNeighbour(takenOffline.id(), false).isEmpty());
        assertTrue(articles.findNeighbour(draft.id(), true).isEmpty());
        assertTrue(articles.findNeighbour(draft.id(), false).isEmpty());
        assertTrue(articles.findNeighbour(pending.id(), true).isEmpty());
        assertTrue(articles.findNeighbour(pending.id(), false).isEmpty());
        assertTrue(articles.findNeighbour(-1L, true).isEmpty());
        assertTrue(articles.findNeighbour(-1L, false).isEmpty());
        // The article that went offline was published between the other two, and is stepped over.
        assertEquals(older.id(), articles.findNeighbour(newer.id(), false).orElseThrow().id());
        assertEquals(newer.id(), articles.findNeighbour(older.id(), true).orElseThrow().id());
    }

    /** A new article is published, so one waiting for its first review is saved with that status directly. */
    private static Article pendingArticle(User author) {
        return save(author, "Waiting for a review", "Body", ArticleStatus.PENDING_REVIEW, null,
                Set.of(tagNamed("Java")));
    }

    /** Records the administrator's decision the way a review does, and returns the article as it is stored
     * afterwards. */
    private static Article review(User admin, Article article, ReviewDecision decision, String reason,
                                  ArticleStatus expected, ArticleStatus next) {
        assertTrue(TestDatabase.reviewEvents().apply(new ReviewEvent(0, article.id(), admin.id(), decision, reason,
                null), expected, next));
        return TestDatabase.articles().findById(article.id()).orElseThrow();
    }

    /** The same decision, stored as made at the given time. */
    private static Article reviewedAt(User admin, Article article, ReviewDecision decision, String reason,
                                      ArticleStatus expected, ArticleStatus next, Instant decidedOn) {
        Article reviewed = review(admin, article, decision, reason, expected, next);
        StoredTimes.lastEventCreatedAt(article.id(), decidedOn);
        return reviewed;
    }

    /** Approves the article the way an administrator's review does. */
    private static Article approve(User admin, Article pending) {
        return review(admin, pending, ReviewDecision.APPROVED, "Looks good", ArticleStatus.PENDING_REVIEW,
                ArticleStatus.PUBLISHED);
    }

    /** The same approval, stored as made at the given time. */
    private static Article approvedAt(User admin, Article pending, Instant approvedOn) {
        return reviewedAt(admin, pending, ReviewDecision.APPROVED, "Looks good", ArticleStatus.PENDING_REVIEW,
                ArticleStatus.PUBLISHED, approvedOn);
    }

    /** An article saved as published without a review, as the first ones were, so that it was published when it
     * was created. */
    private static Article insertedPublishedAt(User author, Instant createdAt) {
        Article inserted = save(author, "Published without a review", "Body", ArticleStatus.PUBLISHED, null, Set.of());
        StoredTimes.articleCreatedAt(inserted.id(), createdAt);
        return TestDatabase.articles().findById(inserted.id()).orElseThrow();
    }

    private static void takeOffline(User admin, Article article) {
        review(admin, article, ReviewDecision.OFFLINE, "Outdated", ArticleStatus.PUBLISHED, ArticleStatus.OFFLINE);
    }

    /** The way an offline article comes back under review: the author's edit makes it a draft, then submits it. */
    private static void resubmit(Article article) {
        assertTrue(TestDatabase.articles().updateStatus(article.id(), ArticleStatus.OFFLINE, ArticleStatus.DRAFT));
        assertTrue(TestDatabase.articles().updateStatus(article.id(), ArticleStatus.DRAFT,
                ArticleStatus.PENDING_REVIEW));
    }

    /** The ids of the author's published articles in the given order, newest or oldest first. */
    private static List<Long> published(User author, String sortBy, boolean descending) {
        return ids(TestDatabase.articles().search(new ArticleQuery("", author.id(), null, "", ArticleStatus.PUBLISHED,
                1, 20, sortBy, descending)));
    }

    /** Every published article in the database, which the integration tests share, oldest first. */
    private static List<Article> listedOldestFirst() {
        return TestDatabase.articles().search(new ArticleQuery("", null, null, "", ArticleStatus.PUBLISHED, 1, 100,
                "published", false)).items();
    }

    private static List<Article> listedNewestFirst() {
        return TestDatabase.articles().search(new ArticleQuery("", null, null, "", ArticleStatus.PUBLISHED, 1, 100,
                "published", true)).items();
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
