package com.zyproject.service;

import com.zyproject.domain.Article;
import com.zyproject.domain.ArticleQuery;
import com.zyproject.domain.ArticleStatus;
import com.zyproject.domain.PageResult;
import com.zyproject.repository.ArticleRepository;

import java.util.List;
import java.util.Optional;

/** In-memory article repository that records what a service asks for. */
final class RecordingArticles implements ArticleRepository {
    ArticleQuery query;
    Article stored;
    Article saved;
    boolean updated;
    ArticleStatus expectedStatus;
    ArticleStatus statusUpdate;
    boolean statusUpdateResult = true;

    @Override
    public Optional<Article> findById(long id) {
        return Optional.ofNullable(stored);
    }

    @Override
    public PageResult<Article> search(ArticleQuery query) {
        this.query = query;
        return new PageResult<>(List.of(), 0, query.page(), query.pageSize());
    }

    @Override
    public Optional<Article> findNeighbour(long articleId, boolean newer) {
        throw new UnsupportedOperationException();
    }

    @Override
    public Article save(Article article) {
        saved = article;
        return article;
    }

    @Override
    public boolean update(Article article) {
        updated = true;
        stored = article;
        return true;
    }

    @Override
    public boolean updateStatus(long articleId, ArticleStatus expected, ArticleStatus next) {
        expectedStatus = expected;
        statusUpdate = next;
        if (!statusUpdateResult || stored == null || stored.status() != expected) {
            return false;
        }
        stored = stored.withStatus(next);
        return true;
    }
}
