package com.zyproject.domain;

import java.time.Instant;

public record Comment(long id, long articleId, long authorId, String authorName, String content, Instant createdAt) {
    public Comment {
        if (content == null || content.isBlank()) {
            throw new IllegalArgumentException("comment content is required");
        }
    }

    /** Unsaved comments have no author name because the name is read from the users table. */
    public Comment(long id, long articleId, long authorId, String content, Instant createdAt) {
        this(id, articleId, authorId, null, content, createdAt);
    }
}
