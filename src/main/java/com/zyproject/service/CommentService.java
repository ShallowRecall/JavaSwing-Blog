package com.zyproject.service;

import com.zyproject.domain.Comment;
import com.zyproject.domain.Role;
import com.zyproject.domain.User;
import com.zyproject.repository.CommentRepository;

import java.util.List;

public final class CommentService {
    private final CommentRepository comments;

    public CommentService(CommentRepository comments) {
        this.comments = comments;
    }

    public Comment add(User author, long articleId, String content) {
        requireUser(author);
        return comments.save(new Comment(0, articleId, author.id(), author.username(), content, null));
    }

    public List<Comment> list(long articleId) {
        return comments.findByArticleId(articleId);
    }

    public boolean delete(User actor, Comment comment) {
        requireUser(actor);
        if (!actor.hasRole(Role.ADMIN) && actor.id() != comment.authorId()) {
            throw new AuthorizationException("只有评论作者或管理员可以删除评论");
        }
        return comments.delete(comment.id());
    }

    private static void requireUser(User user) {
        if (user == null || !user.enabled()) {
            throw new AuthorizationException("请先登录");
        }
    }
}
