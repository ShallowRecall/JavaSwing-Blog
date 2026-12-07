package com.zyproject.domain;

public record ArticleQuery(String keyword, Long authorId, Long categoryId, String tag,
                           ArticleStatus status, int page, int pageSize, String sortBy, boolean descending) {
    public ArticleQuery {
        page = Math.max(1, page);
        // A page number from a visitor is capped, so that its offset always fits an int for the SQL LIMIT.
        page = Math.min(1_000_000, page);
        pageSize = Math.min(100, Math.max(1, pageSize));
        sortBy = sortBy == null || sortBy.isBlank() ? "created_at" : sortBy;
        keyword = keyword == null ? "" : keyword.trim();
        tag = tag == null ? "" : tag.trim();
    }

    public static ArticleQuery firstPage() {
        return new ArticleQuery("", null, null, "", null, 1, 20, "created_at", true);
    }

    public ArticleQuery withStatus(ArticleStatus nextStatus) {
        return new ArticleQuery(keyword, authorId, categoryId, tag, nextStatus, page, pageSize, sortBy, descending);
    }

    public int offset() {
        return (page - 1) * pageSize;
    }
}
