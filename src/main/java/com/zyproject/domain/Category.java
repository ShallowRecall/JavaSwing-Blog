package com.zyproject.domain;

public record Category(long id, String name, String alias, String description) {
    public Category {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("category name is required");
        }
    }
}
