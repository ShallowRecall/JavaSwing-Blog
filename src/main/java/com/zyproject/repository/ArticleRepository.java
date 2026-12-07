package com.zyproject.repository;

import com.zyproject.domain.Article;
import com.zyproject.domain.ArticleQuery;
import com.zyproject.domain.ArticleStatus;
import com.zyproject.domain.PageResult;

import java.util.Optional;

public interface ArticleRepository {
    Optional<Article> findById(long id);

    PageResult<Article> search(ArticleQuery query);

    /**
     * The published article published just after ({@code newer}) or just before ({@code !newer}) the given one.
     * Articles are ordered by the time they were published, which is their first approval or, when they were never
     * approved, their creation; articles published at the same second are ordered by id. Returns empty when the
     * article is the newest or the oldest, and when it does not exist or is not published.
     */
    Optional<Article> findNeighbour(long articleId, boolean newer);

    Article save(Article article);

    boolean update(Article article);

    /** Moves the article from {@code expected} to {@code next}; false when it is missing or no longer in {@code expected}. */
    boolean updateStatus(long articleId, ArticleStatus expected, ArticleStatus next);
}
