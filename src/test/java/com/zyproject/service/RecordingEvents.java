package com.zyproject.service;

import com.zyproject.domain.ArticleStatus;
import com.zyproject.domain.ReviewEvent;
import com.zyproject.repository.ReviewEventRepository;

import java.time.Instant;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;

/** In-memory review log that remembers the newest event and moves the article store the way the database would. */
final class RecordingEvents implements ReviewEventRepository {
    ReviewEvent newest;
    ArticleStatus expected;
    ArticleStatus next;
    private final RecordingArticles articles;
    private boolean applied = true;

    RecordingEvents() {
        this(null);
    }

    RecordingEvents(RecordingArticles articles) {
        this.articles = articles;
    }

    void refuseApplications() {
        applied = false;
    }

    @Override
    public boolean apply(ReviewEvent event, ArticleStatus expected, ArticleStatus next) {
        if (!applied) {
            return false;
        }
        this.expected = expected;
        this.next = next;
        newest = event;
        if (articles != null) {
            articles.stored = articles.stored.withStatus(next);
        }
        return true;
    }

    @Override
    public Optional<ReviewEvent> findLatest(long articleId) {
        return Optional.ofNullable(newest);
    }

    @Override
    public Map<Long, Instant> firstApprovals(Collection<Long> articleIds) {
        throw new UnsupportedOperationException();
    }
}
