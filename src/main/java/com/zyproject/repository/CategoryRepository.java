package com.zyproject.repository;

import com.zyproject.domain.Category;

import java.util.List;

public interface CategoryRepository {
    List<Category> findAll();
}
