package com.zyproject.jdbc;

import com.zaxxer.hikari.HikariDataSource;
import com.zyproject.TestDatabase;
import com.zyproject.domain.Article;
import com.zyproject.domain.ArticleStatus;
import com.zyproject.domain.ReviewDecision;
import com.zyproject.domain.ReviewEvent;
import com.zyproject.domain.Role;
import com.zyproject.domain.User;
import com.zyproject.repository.ArticleRepository;
import com.zyproject.repository.DataAccessException;
import com.zyproject.repository.ReviewEventRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@EnabledIfSystemProperty(named = "blog.it", matches = "true", disabledReason = "Set -Dblog.it=true to run database integration tests; Docker is required")
class JdbcReviewEventRepositoryIT {
    /** Days long past, in a week no other integration test publishes in. */
    private static final Instant MONDAY = Instant.parse("2021-01-04T00:00:00Z");
    private static final Instant TUESDAY = MONDAY.plusSeconds(86_400);
    private static final Instant WEDNESDAY = TUESDAY.plusSeconds(86_400);

    private final ReviewEventRepository events = TestDatabase.reviewEvents();
    private final ArticleRepository articles = TestDatabase.articles();

    @Test
    void findLatestReturnsTheNewestEventOfTheArticle() {
        Article article = pendingArticle();
        User admin = TestDatabase.newUser(Role.ADMIN);

        assertTrue(apply(article, admin, ReviewDecision.REJECTED, "Needs work", ArticleStatus.PENDING_REVIEW,
                ArticleStatus.DRAFT));
        assertTrue(articles.updateStatus(article.id(), ArticleStatus.DRAFT, ArticleStatus.PENDING_REVIEW));
        assertTrue(apply(article, admin, ReviewDecision.APPROVED, "Looks good", ArticleStatus.PENDING_REVIEW,
                ArticleStatus.PUBLISHED));
        assertTrue(apply(article, admin, ReviewDecision.OFFLINE, "Outdated", ArticleStatus.PUBLISHED,
                ArticleStatus.OFFLINE));

        ReviewEvent latest = events.findLatest(article.id()).orElseThrow();
        assertEquals(ReviewDecision.OFFLINE, latest.decision());
        assertEquals("Outdated", latest.reason());
        assertEquals(admin.id(), latest.reviewerId());
        assertEquals(article.id(), latest.articleId());
        assertNotNull(latest.createdAt());
        assertEquals(ArticleStatus.OFFLINE, articles.findById(article.id()).orElseThrow().status());
    }

    @Test
    void anArticleOutsideTheExpectedStatusIsNeitherMovedNorLogged() {
        Article published = TestDatabase.newArticle(TestDatabase.newUser(Role.AUTHOR));
        User admin = TestDatabase.newUser(Role.ADMIN);

        assertFalse(apply(published, admin, ReviewDecision.APPROVED, "Fine", ArticleStatus.PENDING_REVIEW,
                ArticleStatus.PUBLISHED));
        assertFalse(apply(published, admin, ReviewDecision.REJECTED, "Too late", ArticleStatus.PENDING_REVIEW,
                ArticleStatus.DRAFT));
        assertFalse(events.apply(new ReviewEvent(0, -1, admin.id(), ReviewDecision.OFFLINE, "", null),
                ArticleStatus.PUBLISHED, ArticleStatus.OFFLINE));

        assertEquals(ArticleStatus.PUBLISHED, articles.findById(published.id()).orElseThrow().status());
        assertTrue(events.findLatest(published.id()).isEmpty());
    }

    @Test
    void anEventThatCannotBeStoredRollsTheStatusBack() {
        Article article = pendingArticle();
        User admin = TestDatabase.newUser(Role.ADMIN);

        assertThrows(DataAccessException.class, () -> events.apply(new ReviewEvent(0, article.id(), admin.id(),
                ReviewDecision.APPROVED, "x".repeat(1001), null), ArticleStatus.PENDING_REVIEW, ArticleStatus.PUBLISHED));

        assertEquals(ArticleStatus.PENDING_REVIEW, articles.findById(article.id()).orElseThrow().status());
        assertTrue(events.findLatest(article.id()).isEmpty());
    }

    @Test
    void eventsOfOneArticleDoNotLeakIntoAnother() {
        User admin = TestDatabase.newUser(Role.ADMIN);
        Article approvedArticle = pendingArticle();
        Article rejectedArticle = pendingArticle();
        Article unreviewedArticle = TestDatabase.newArticle(TestDatabase.newUser(Role.AUTHOR));

        assertTrue(apply(approvedArticle, admin, ReviewDecision.APPROVED, "Fine", ArticleStatus.PENDING_REVIEW,
                ArticleStatus.PUBLISHED));
        assertTrue(apply(rejectedArticle, admin, ReviewDecision.REJECTED, "Needs work", ArticleStatus.PENDING_REVIEW,
                ArticleStatus.DRAFT));

        ReviewEvent latest = events.findLatest(rejectedArticle.id()).orElseThrow();
        assertEquals(ReviewDecision.REJECTED, latest.decision());
        assertEquals("Needs work", latest.reason());
        assertEquals(ReviewDecision.APPROVED,
                events.findLatest(approvedArticle.id()).orElseThrow().decision());
        assertTrue(events.findLatest(unreviewedArticle.id()).isEmpty());
    }

    @Test
    void firstApprovalsGivesEachOfSeveralArticlesTheTimeOfItsFirstApproval() {
        User admin = TestDatabase.newUser(Role.ADMIN);
        Article approved = pendingArticle();
        Article approvedLater = pendingArticle();
        Article approvedLast = pendingArticle();
        applyAt(approved, admin, ReviewDecision.APPROVED, "Fine", ArticleStatus.PENDING_REVIEW,
                ArticleStatus.PUBLISHED, MONDAY);
        applyAt(approvedLater, admin, ReviewDecision.APPROVED, "Also fine", ArticleStatus.PENDING_REVIEW,
                ArticleStatus.PUBLISHED, TUESDAY);
        applyAt(approvedLast, admin, ReviewDecision.APPROVED, "Fine too", ArticleStatus.PENDING_REVIEW,
                ArticleStatus.PUBLISHED, WEDNESDAY);

        assertEquals(Map.of(approved.id(), MONDAY, approvedLater.id(), TUESDAY, approvedLast.id(), WEDNESDAY),
                events.firstApprovals(List.of(approvedLast.id(), approved.id(), approvedLater.id(), approved.id())));
    }

    @Test
    void anArticleThatWasOnlySubmittedOrRejectedHasNoFirstApproval() {
        User author = TestDatabase.newUser(Role.AUTHOR);
        User admin = TestDatabase.newUser(Role.ADMIN);
        Article rejected = pendingArticle();
        Article submitted = TestDatabase.articles().save(new Article(0, author.id(), "Submitted", "Body",
                ArticleStatus.DRAFT, null, Set.of(), null, null));
        applyAt(rejected, admin, ReviewDecision.REJECTED, "Needs work", ArticleStatus.PENDING_REVIEW,
                ArticleStatus.DRAFT, MONDAY);
        applyAt(submitted, admin, ReviewDecision.SUBMITTED, "", ArticleStatus.DRAFT, ArticleStatus.PENDING_REVIEW,
                MONDAY);

        assertEquals(Map.of(), events.firstApprovals(List.of(rejected.id(), submitted.id(), -1L)));
    }

    @Test
    void theTimeIsThatOfTheFirstApprovalWhateverElseHappenedToTheArticle() {
        Article approvedAgain = pendingArticle();
        Article approvedAfterARejection = pendingArticle();
        User admin = TestDatabase.newUser(Role.ADMIN);
        applyAt(approvedAgain, admin, ReviewDecision.APPROVED, "Fine", ArticleStatus.PENDING_REVIEW,
                ArticleStatus.PUBLISHED, MONDAY);
        applyAt(approvedAfterARejection, admin, ReviewDecision.REJECTED, "Needs work", ArticleStatus.PENDING_REVIEW,
                ArticleStatus.DRAFT, MONDAY);
        assertTrue(articles.updateStatus(approvedAfterARejection.id(), ArticleStatus.DRAFT,
                ArticleStatus.PENDING_REVIEW));
        applyAt(approvedAfterARejection, admin, ReviewDecision.APPROVED, "Better", ArticleStatus.PENDING_REVIEW,
                ArticleStatus.PUBLISHED, TUESDAY);
        applyAt(approvedAgain, admin, ReviewDecision.OFFLINE, "Outdated", ArticleStatus.PUBLISHED,
                ArticleStatus.OFFLINE, TUESDAY);
        assertTrue(articles.updateStatus(approvedAgain.id(), ArticleStatus.OFFLINE, ArticleStatus.DRAFT));
        assertTrue(articles.updateStatus(approvedAgain.id(), ArticleStatus.DRAFT, ArticleStatus.PENDING_REVIEW));
        applyAt(approvedAgain, admin, ReviewDecision.APPROVED, "Back", ArticleStatus.PENDING_REVIEW,
                ArticleStatus.PUBLISHED, WEDNESDAY);

        assertEquals(Map.of(approvedAgain.id(), MONDAY, approvedAfterARejection.id(), TUESDAY),
                events.firstApprovals(List.of(approvedAgain.id(), approvedAfterARejection.id())));
    }

    @Test
    void firstApprovalsOfNothingIsEmptyAndReadsNoDatabase() {
        ReviewEventRepository disconnected = new JdbcReviewEventRepository(new HikariDataSource());

        assertEquals(Map.of(), disconnected.firstApprovals(List.of()));
        assertThrows(RuntimeException.class, () -> disconnected.findLatest(1));
    }

    private boolean apply(Article article, User admin, ReviewDecision decision, String reason,
                          ArticleStatus expected, ArticleStatus next) {
        return events.apply(new ReviewEvent(0, article.id(), admin.id(), decision, reason, null), expected, next);
    }

    /** The same decision, stored as made at the given time, which saves the test a wait for the clock. */
    private void applyAt(Article article, User admin, ReviewDecision decision, String reason, ArticleStatus expected,
                         ArticleStatus next, Instant madeAt) {
        assertTrue(apply(article, admin, decision, reason, expected, next));
        StoredTimes.lastEventCreatedAt(article.id(), madeAt);
    }

    /** New articles are published, so a pending one is created by moving it through the workflow's first step. */
    private static Article pendingArticle() {
        Article article = TestDatabase.newArticle(TestDatabase.newUser(Role.AUTHOR));
        assertTrue(TestDatabase.articles().updateStatus(article.id(), ArticleStatus.PUBLISHED,
                ArticleStatus.PENDING_REVIEW));
        return article;
    }
}
