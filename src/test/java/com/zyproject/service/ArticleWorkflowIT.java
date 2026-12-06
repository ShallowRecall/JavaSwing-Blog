package com.zyproject.service;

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
import com.zyproject.repository.DataAccessException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@EnabledIfSystemProperty(named = "blog.it", matches = "true", disabledReason = "Set -Dblog.it=true to run database integration tests; Docker is required")
class ArticleWorkflowIT {
    private final ArticleRepository repository = TestDatabase.articles();
    private final ArticleService articles = new ArticleService(repository);
    private final ModerationService moderation = new ModerationService(repository, TestDatabase.reviewEvents());

    @Test
    void draftIsHiddenFromReadersUntilAnAdminApprovesIt() {
        User author = TestDatabase.newUser(Role.AUTHOR);
        User admin = TestDatabase.newUser(Role.ADMIN);
        User reader = TestDatabase.newUser(Role.READER);
        String token = UUID.randomUUID().toString();

        Article draft = articles.save(author, draft("Hidden while pending " + token));

        assertEquals(ArticleStatus.DRAFT, draft.status());
        assertEquals(author.id(), draft.authorId());
        assertEquals(author.username(), draft.authorName());
        assertSearchResult(visibleTo(reader, token));
        assertSearchResult(ownedBy(author, token), draft);

        articles.submitForReview(author, draft.id());

        Article pending = load(draft.id());
        assertEquals(ArticleStatus.PENDING_REVIEW, pending.status());
        assertSearchResult(visibleTo(reader, token));
        assertSearchResult(ownedBy(author, token), pending);

        Article approved = moderation.review(admin, draft.id(), ReviewDecision.APPROVED, "Well written");

        assertEquals(ArticleStatus.PUBLISHED, approved.status());
        assertSearchResult(visibleTo(reader, token), approved);
        assertEquals(ReviewDecision.APPROVED,
                moderation.latestDecision(draft.id()).orElseThrow().decision());
    }

    @Test
    void authorCannotEditAPendingOrPublishedArticle() {
        User author = TestDatabase.newUser(Role.AUTHOR);
        User admin = TestDatabase.newUser(Role.ADMIN);
        Article draft = articles.save(author, draft("Locked article"));
        articles.submitForReview(author, draft.id());
        Article pending = load(draft.id());
        Article revision = new Article(pending.id(), author.id(), "Rewritten", "Rewritten body",
                ArticleStatus.DRAFT, null, Set.of(), null, null);

        assertThrows(BusinessRuleException.class, () -> articles.save(author, revision));

        assertEquals(pending, load(draft.id()));

        moderation.review(admin, draft.id(), ReviewDecision.APPROVED, "Fine as it is");

        assertThrows(BusinessRuleException.class, () -> articles.save(author, revision));

        Article published = load(draft.id());
        assertEquals(ArticleStatus.PUBLISHED, published.status());
        assertEquals(pending.title(), published.title());
        assertEquals(pending.content(), published.content());
    }

    @Test
    void authorCannotEditAnotherAuthorsArticle() {
        User owner = TestDatabase.newUser(Role.AUTHOR);
        User intruder = TestDatabase.newUser(Role.AUTHOR);
        User reader = TestDatabase.newUser(Role.READER);
        Article draft = articles.save(owner, draft("Owned article"));
        Article forged = new Article(draft.id(), intruder.id(), "Hijacked", "Hijacked body",
                ArticleStatus.DRAFT, null, Set.of(), null, null);

        assertThrows(AuthorizationException.class, () -> articles.save(intruder, forged));
        assertThrows(AuthorizationException.class, () -> articles.submitForReview(intruder, draft.id()));
        assertThrows(AuthorizationException.class, () -> articles.save(reader, draft("Reader article")));

        assertEquals(draft, load(draft.id()));
    }

    @Test
    void adminEditKeepsThePublishedStatusAndTheOriginalAuthor() {
        User author = TestDatabase.newUser(Role.AUTHOR);
        User admin = TestDatabase.newUser(Role.ADMIN);
        Category category = TestDatabase.categories().findAll().get(0);
        Set<Tag> tags = new HashSet<>(TestDatabase.tags().findAll());
        Article draft = articles.save(author, draft("Reviewed by admin"));
        articles.submitForReview(author, draft.id());
        moderation.review(admin, draft.id(), ReviewDecision.APPROVED, "Fine");
        Article published = load(draft.id());

        Article edited = articles.save(admin, new Article(published.id(), admin.id(), admin.username(),
                "Corrected by admin", "Corrected body", ArticleStatus.DRAFT, category, tags,
                published.createdAt(), published.updatedAt()));

        assertEquals(ArticleStatus.PUBLISHED, edited.status());
        assertEquals(author.id(), edited.authorId());
        assertEquals(author.username(), edited.authorName());
        assertEquals("Corrected by admin", edited.title());
        assertEquals("Corrected body", edited.content());
        assertEquals(category, edited.category());
        assertEquals(tags, edited.tags());
        assertEquals(edited, load(draft.id()));
    }

    @Test
    void rejectionReturnsTheArticleToDraftAndKeepsTheReason() {
        User author = TestDatabase.newUser(Role.AUTHOR);
        User admin = TestDatabase.newUser(Role.ADMIN);
        Article draft = articles.save(author, draft("Needs references"));
        articles.submitForReview(author, draft.id());

        Article rejected = moderation.review(admin, draft.id(), ReviewDecision.REJECTED, "Please cite your sources");

        assertEquals(ArticleStatus.DRAFT, rejected.status());
        ReviewEvent decision = moderation.latestDecision(draft.id()).orElseThrow();
        assertEquals(ReviewDecision.REJECTED, decision.decision());
        assertEquals("Please cite your sources", decision.reason());
        assertEquals(admin.id(), decision.reviewerId());
        assertEquals(draft.id(), decision.articleId());

        Article revised = articles.save(author, new Article(draft.id(), author.id(), "With references",
                "Now with sources", ArticleStatus.DRAFT, null, Set.of(), null, null));

        assertEquals(ArticleStatus.DRAFT, revised.status());
        assertEquals("With references", revised.title());

        articles.submitForReview(author, draft.id());
        moderation.review(admin, draft.id(), ReviewDecision.APPROVED, "Thanks");

        ReviewEvent latest = moderation.latestDecision(draft.id()).orElseThrow();
        assertEquals(ReviewDecision.APPROVED, latest.decision());
        assertEquals("Thanks", latest.reason());
    }

    @Test
    void offlineArticleIsHiddenFromReadersAndCanBeRepairedByTheAuthor() {
        User author = TestDatabase.newUser(Role.AUTHOR);
        User admin = TestDatabase.newUser(Role.ADMIN);
        User reader = TestDatabase.newUser(Role.READER);
        String token = UUID.randomUUID().toString();
        Article draft = articles.save(author, draft("Breaking the rules " + token));
        articles.submitForReview(author, draft.id());
        moderation.review(admin, draft.id(), ReviewDecision.APPROVED, "Published");
        assertEquals(1, visibleTo(reader, token).total());

        Article offline = moderation.review(admin, draft.id(), ReviewDecision.OFFLINE, "Violates the rules");

        assertEquals(ArticleStatus.OFFLINE, offline.status());
        assertEquals(0, visibleTo(reader, token).total());
        assertEquals("Violates the rules", moderation.latestDecision(draft.id()).orElseThrow().reason());

        Article repaired = articles.save(author, new Article(draft.id(), author.id(), "Fixed " + token,
                "Fixed body", ArticleStatus.DRAFT, null, Set.of(), null, null));

        assertEquals(ArticleStatus.DRAFT, repaired.status());
        assertEquals(author.id(), repaired.authorId());
        assertEquals(0, visibleTo(reader, token).total());

        articles.submitForReview(author, draft.id());

        assertEquals(ArticleStatus.PENDING_REVIEW, load(draft.id()).status());
    }

    @Test
    void aDecisionThatCannotBeRecordedLeavesTheArticleUntouched() {
        User author = TestDatabase.newUser(Role.AUTHOR);
        User admin = TestDatabase.newUser(Role.ADMIN);
        Article draft = articles.save(author, draft("Rejected with an oversized reason"));
        articles.submitForReview(author, draft.id());

        assertThrows(DataAccessException.class,
                () -> moderation.review(admin, draft.id(), ReviewDecision.REJECTED, "理".repeat(1001)));

        assertEquals(ArticleStatus.PENDING_REVIEW, load(draft.id()).status());
        assertTrue(moderation.latestDecision(draft.id()).isEmpty());
    }

    private Article load(long id) {
        return repository.findById(id).orElseThrow();
    }

    private PageResult<Article> visibleTo(User viewer, String token) {
        return articles.findPage(new ArticleQuery(token, null, null, "", null, 1, 20, "created_at", true), viewer);
    }

    private PageResult<Article> ownedBy(User author, String token) {
        return articles.findPage(new ArticleQuery(token, author.id(), null, "", null, 1, 20, "created_at", true),
                author);
    }

    private static Article draft(String title) {
        return new Article(0, 0, title, "Body of the article", ArticleStatus.DRAFT, null, Set.of(), null, null);
    }

    private static void assertSearchResult(PageResult<Article> result, Article... expected) {
        Set<Long> expectedIds = Arrays.stream(expected).map(Article::id).collect(Collectors.toSet());
        assertEquals(expectedIds, result.items().stream().map(Article::id).collect(Collectors.toSet()));
        assertEquals(expectedIds.size(), result.total());
    }
}
