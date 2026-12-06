package com.zyproject.repository;

import com.zyproject.domain.Comment;

import java.util.List;

public interface CommentRepository {
    Comment save(Comment comment);

    List<Comment> findByArticleId(long articleId);

    boolean delete(long commentId);
}
