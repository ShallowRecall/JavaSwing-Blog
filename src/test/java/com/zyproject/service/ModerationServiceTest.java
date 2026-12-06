package com.zyproject.service;

import com.zyproject.domain.Article;
import com.zyproject.domain.ArticleStatus;
import com.zyproject.domain.ReviewDecision;
import com.zyproject.domain.ReviewEvent;
import com.zyproject.domain.Role;
import com.zyproject.domain.User;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModerationServiceTest {
    private static final User ADMIN = new User(1, "admin", "hash", EnumSet.of(Role.ADMIN), true);
    private static final User AUTHOR = new User(7, "author", "hash", EnumSet.of(Role.AUTHOR), true);
    private static final User READER = new User(4, "reader", "hash", EnumSet.of(Role.READER), true);

    @Test
    void onlyAdministratorsCanReview() {
        RecordingArticles articles = withArticle(3, ArticleStatus.PENDING_REVIEW);
        ModerationService service = new ModerationService(articles, new RecordingEvents());

        assertThrows(AuthorizationException.class, () -> service.review(AUTHOR, 3, ReviewDecision.APPROVED, ""));
        assertThrows(AuthorizationException.class, () -> service.review(READER, 3, ReviewDecision.OFFLINE, ""));
        assertEquals(ArticleStatus.PENDING_REVIEW, articles.stored.status());
    }

    @Test
    void approvalPublishesTheArticleAndRecordsTheDecision() {
        RecordingArticles articles = withArticle(3, ArticleStatus.PENDING_REVIEW);
        RecordingEvents events = new RecordingEvents(articles);

        Article published = new ModerationService(articles, events).review(ADMIN, 3, ReviewDecision.APPROVED, "");

        assertEquals(ArticleStatus.PUBLISHED, published.status());
        assertEquals(ArticleStatus.PENDING_REVIEW, events.expected);
        assertEquals(ArticleStatus.PUBLISHED, events.next);
        assertEquals(ReviewDecision.APPROVED, events.newest.decision());
        assertEquals(3, events.newest.articleId());
        assertEquals(ADMIN.id(), events.newest.reviewerId());
    }

    @Test
    void rejectionReturnsTheArticleToDraftAndKeepsTheReason() {
        RecordingArticles articles = withArticle(3, ArticleStatus.PENDING_REVIEW);
        RecordingEvents events = new RecordingEvents(articles);

        Article rejected = new ModerationService(articles, events)
                .review(ADMIN, 3, ReviewDecision.REJECTED, "请补充示例代码");

        assertEquals(ArticleStatus.DRAFT, rejected.status());
        assertEquals("请补充示例代码", events.newest.reason());
    }

    @Test
    void onlyPublishedArticlesCanBeTakenOffline() {
        RecordingArticles articles = withArticle(3, ArticleStatus.PENDING_REVIEW);
        RecordingEvents events = new RecordingEvents(articles);
        ModerationService service = new ModerationService(articles, events);

        assertThrows(BusinessRuleException.class, () -> service.review(ADMIN, 3, ReviewDecision.OFFLINE, ""));
        assertNull(events.newest);

        articles.stored = withArticle(3, ArticleStatus.PUBLISHED).stored;
        assertEquals(ArticleStatus.OFFLINE, service.review(ADMIN, 3, ReviewDecision.OFFLINE, "").status());
    }

    @Test
    void pendingArticlesCannotBeApprovedTwice() {
        RecordingArticles articles = withArticle(3, ArticleStatus.PENDING_REVIEW);
        ModerationService service = new ModerationService(articles, new RecordingEvents(articles));
        service.review(ADMIN, 3, ReviewDecision.APPROVED, "");

        assertThrows(BusinessRuleException.class, () -> service.review(ADMIN, 3, ReviewDecision.APPROVED, ""));
        assertEquals(ArticleStatus.PUBLISHED, articles.stored.status());
    }

    @Test
    void aReviewThatLostARaceIsReportedAndLeavesNoEvent() {
        RecordingArticles articles = withArticle(3, ArticleStatus.PENDING_REVIEW);
        RecordingEvents events = new RecordingEvents(articles);
        events.refuseApplications();

        BusinessRuleException failure = assertThrows(BusinessRuleException.class,
                () -> new ModerationService(articles, events).review(ADMIN, 3, ReviewDecision.APPROVED, ""));

        assertEquals("文章状态已变更，请刷新后重试", failure.getMessage());
        assertNull(events.newest);
        assertEquals(ArticleStatus.PENDING_REVIEW, articles.stored.status());
    }

    @Test
    void latestDecisionComesFromTheReviewLog() {
        RecordingEvents events = new RecordingEvents();
        events.newest = new ReviewEvent(9, 3, ADMIN.id(), ReviewDecision.REJECTED, "太短", null);

        assertTrue(new ModerationService(new RecordingArticles(), events).latestDecision(3).isPresent());
    }

    private static RecordingArticles withArticle(long id, ArticleStatus status) {
        RecordingArticles articles = new RecordingArticles();
        articles.stored = new Article(id, AUTHOR.id(), "标题", "内容", status, null, null, null, null);
        return articles;
    }
}
