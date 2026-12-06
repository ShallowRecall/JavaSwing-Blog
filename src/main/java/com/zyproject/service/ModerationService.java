package com.zyproject.service;

import com.zyproject.domain.Article;
import com.zyproject.domain.ArticleStatus;
import com.zyproject.domain.ReviewDecision;
import com.zyproject.domain.ReviewEvent;
import com.zyproject.domain.Role;
import com.zyproject.domain.User;
import com.zyproject.repository.ArticleRepository;
import com.zyproject.repository.ReviewEventRepository;

import java.util.Optional;

public final class ModerationService {
    private final ArticleRepository articles;
    private final ReviewEventRepository events;

    public ModerationService(ArticleRepository articles, ReviewEventRepository events) {
        this.articles = articles;
        this.events = events;
    }

    public Article review(User reviewer, long articleId, ReviewDecision decision, String reason) {
        requireAdmin(reviewer);
        if (decision == null) {
            throw new IllegalArgumentException("decision is required");
        }
        Transition transition = Transition.of(decision);
        ArticleStatus current = articles.findById(articleId)
                .orElseThrow(() -> new NotFoundException("文章不存在")).status();
        if (current != transition.required()) {
            throw new BusinessRuleException(transition.message());
        }
        ReviewEvent event = new ReviewEvent(0, articleId, reviewer.id(), decision, reason, null);
        // apply repeats the status check inside its transaction, so a review that raced another one is reported
        // instead of being recorded twice.
        if (!events.apply(event, transition.required(), transition.next())) {
            throw new BusinessRuleException("文章状态已变更，请刷新后重试");
        }
        return articles.findById(articleId).orElseThrow(() -> new NotFoundException("文章不存在"));
    }

    /** Most recent approve, reject, or offline decision, so authors can read the reviewer's reason. */
    public Optional<ReviewEvent> latestDecision(long articleId) {
        return events.findLatest(articleId);
    }

    private static void requireAdmin(User user) {
        if (user == null || !user.hasRole(Role.ADMIN)) {
            throw new AuthorizationException("需要管理员权限");
        }
    }

    /** The status a decision needs, the status it produces, and the message for an article in another status. */
    private record Transition(ArticleStatus required, ArticleStatus next, String message) {
        static Transition of(ReviewDecision decision) {
            return switch (decision) {
                case APPROVED -> new Transition(ArticleStatus.PENDING_REVIEW, ArticleStatus.PUBLISHED,
                        "只有待审核的文章可以通过");
                case REJECTED -> new Transition(ArticleStatus.PENDING_REVIEW, ArticleStatus.DRAFT,
                        "只有待审核的文章可以驳回");
                case OFFLINE -> new Transition(ArticleStatus.PUBLISHED, ArticleStatus.OFFLINE,
                        "只有已发布的文章可以下线");
                case SUBMITTED -> throw new BusinessRuleException("管理员不能代作者提交文章");
            };
        }
    }
}
