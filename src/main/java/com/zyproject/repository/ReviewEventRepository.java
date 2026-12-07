package com.zyproject.repository;

import com.zyproject.domain.ArticleStatus;
import com.zyproject.domain.ReviewEvent;

import java.time.Instant;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;

public interface ReviewEventRepository {
    /**
     * Records a decision and moves its article from {@code expected} to {@code next} as one transaction, so the
     * review log and the article status never disagree. Returns false when the article is missing or is no
     * longer in {@code expected}.
     */
    boolean apply(ReviewEvent event, ArticleStatus expected, ArticleStatus next);

    Optional<ReviewEvent> findLatest(long articleId);

    /**
     * For each of the given articles that was ever approved, the time of its first approval, so an article that
     * goes offline and is approved again keeps the time it was first published. Articles that were only submitted
     * or rejected, and unknown ids, get no entry. An empty collection returns an empty map without reading the
     * database.
     */
    Map<Long, Instant> firstApprovals(Collection<Long> articleIds);
}
