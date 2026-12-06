package com.zyproject.service;

import com.zyproject.domain.User;
import com.zyproject.repository.LikeRepository;

public final class LikeService {
    private final LikeRepository likes;

    public LikeService(LikeRepository likes) {
        this.likes = likes;
    }

    public boolean like(User user, long articleId) {
        requireUser(user);
        return likes.add(articleId, user.id());
    }

    public boolean unlike(User user, long articleId) {
        requireUser(user);
        return likes.remove(articleId, user.id());
    }

    public boolean hasLiked(User user, long articleId) {
        requireUser(user);
        return likes.exists(articleId, user.id());
    }

    public long count(long articleId) {
        return likes.count(articleId);
    }

    private static void requireUser(User user) {
        if (user == null || !user.enabled()) {
            throw new AuthorizationException("请先登录");
        }
    }
}
