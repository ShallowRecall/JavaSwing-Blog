package com.zyproject.domain;

public record Tag(long id, String name, String alias, String description) {
    public Tag {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("tag name is required");
        }
    }
}
