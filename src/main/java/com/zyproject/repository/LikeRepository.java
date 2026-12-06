package com.zyproject.repository;

public interface LikeRepository {
    boolean exists(long articleId, long userId);

    boolean add(long articleId, long userId);

    boolean remove(long articleId, long userId);

    long count(long articleId);
}
