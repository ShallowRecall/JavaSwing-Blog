package com.zyproject.domain;

import java.time.Instant;
import java.util.Set;

public record Article(long id, long authorId, String authorName, String title, String content, ArticleStatus status,
                      Category category, Set<Tag> tags, Instant createdAt, Instant updatedAt) {
    public Article {
        if (title == null || title.isBlank()) {
            throw new IllegalArgumentException("article title is required");
        }
        if (content == null) {
            content = "";
        }
        status = status == null ? ArticleStatus.DRAFT : status;
        tags = tags == null ? Set.of() : Set.copyOf(tags);
    }

    /** Unsaved articles have no author name because the name is read from the users table. */
    public Article(long id, long authorId, String title, String content, ArticleStatus status, Category category,
                   Set<Tag> tags, Instant createdAt, Instant updatedAt) {
        this(id, authorId, null, title, content, status, category, tags, createdAt, updatedAt);
    }

    public Article withStatus(ArticleStatus nextStatus) {
        return new Article(id, authorId, authorName, title, content, nextStatus, category, tags, createdAt, updatedAt);
    }
}
