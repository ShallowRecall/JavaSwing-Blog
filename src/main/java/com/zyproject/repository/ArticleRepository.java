package com.zyproject.repository;

import com.zyproject.domain.Article;
import com.zyproject.domain.ArticleQuery;
import com.zyproject.domain.ArticleStatus;
import com.zyproject.domain.PageResult;

import java.util.Optional;

public interface ArticleRepository {
    Optional<Article> findById(long id);

    PageResult<Article> search(ArticleQuery query);

    Article save(Article article);

    boolean update(Article article);

    /** Moves the article from {@code expected} to {@code next}; false when it is missing or no longer in {@code expected}. */
    boolean updateStatus(long articleId, ArticleStatus expected, ArticleStatus next);
}
