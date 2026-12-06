package com.zyproject.service;

import com.zyproject.domain.Category;
import com.zyproject.domain.Tag;
import com.zyproject.repository.CategoryRepository;
import com.zyproject.repository.TagRepository;

import java.util.List;

/** Categories and tags that authors attach to articles. */
public final class TaxonomyService {
    private final CategoryRepository categories;
    private final TagRepository tags;

    public TaxonomyService(CategoryRepository categories, TagRepository tags) {
        this.categories = categories;
        this.tags = tags;
    }

    public List<Category> categories() {
        return categories.findAll();
    }

    public List<Tag> tags() {
        return tags.findAll();
    }
}
