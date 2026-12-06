package com.zyproject.repository;

import com.zyproject.domain.ArticleStatus;
import com.zyproject.domain.ReviewEvent;

import java.util.Optional;

public interface ReviewEventRepository {
    /**
     * Records a decision and moves its article from {@code expected} to {@code next} as one transaction, so the
     * review log and the article status never disagree. Returns false when the article is missing or is no
     * longer in {@code expected}.
     */
    boolean apply(ReviewEvent event, ArticleStatus expected, ArticleStatus next);

    Optional<ReviewEvent> findLatest(long articleId);
}
