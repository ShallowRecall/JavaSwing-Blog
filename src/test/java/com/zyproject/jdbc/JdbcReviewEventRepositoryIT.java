package com.zyproject.jdbc;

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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@EnabledIfSystemProperty(named = "blog.it", matches = "true", disabledReason = "Set -Dblog.it=true to run database integration tests; Docker is required")
class JdbcReviewEventRepositoryIT {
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

    private boolean apply(Article article, User admin, ReviewDecision decision, String reason,
                          ArticleStatus expected, ArticleStatus next) {
        return events.apply(new ReviewEvent(0, article.id(), admin.id(), decision, reason, null), expected, next);
    }

    /** New articles are published, so a pending one is created by moving it through the workflow's first step. */
    private static Article pendingArticle() {
        Article article = TestDatabase.newArticle(TestDatabase.newUser(Role.AUTHOR));
        assertTrue(TestDatabase.articles().updateStatus(article.id(), ArticleStatus.PUBLISHED,
                ArticleStatus.PENDING_REVIEW));
        return article;
    }
}
