package com.zyproject.domain;

import java.util.List;

public record PageResult<T>(List<T> items, long total, int page, int pageSize) {
    public PageResult {
        items = items == null ? List.of() : List.copyOf(items);
        total = Math.max(0, total);
        page = Math.max(1, page);
        pageSize = Math.max(1, pageSize);
    }

    public int totalPages() {
        return (int) Math.max(1, (total + pageSize - 1) / pageSize);
    }
}
