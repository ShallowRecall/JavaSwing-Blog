package com.zyproject.repository;

import com.zyproject.domain.Tag;

import java.util.List;

public interface TagRepository {
    List<Tag> findAll();
}
