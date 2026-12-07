package com.zyproject.domain;

public record ArticleQuery(String keyword, Long authorId, Long categoryId, String tag,
                           ArticleStatus status, int page, int pageSize, String sortBy, boolean descending) {
    /** The names {@code sortBy} accepts; any other name orders by {@link #SORT_CREATED_AT}. */
    public static final String SORT_CREATED_AT = "created_at";
    public static final String SORT_UPDATED_AT = "updated_at";
    public static final String SORT_TITLE = "title";
    public static final String SORT_STATUS = "status";
    /**
     * The time the article was published: that of its first approval, or of its creation when it was never approved.
     * An article that goes offline and is approved again keeps the earlier time.
     */
    public static final String SORT_PUBLISHED = "published";

    public ArticleQuery {
        page = Math.max(1, page);
        // A page number from a visitor is capped, so that its offset always fits an int for the SQL LIMIT.
        page = Math.min(1_000_000, page);
        pageSize = Math.min(100, Math.max(1, pageSize));
        sortBy = sortBy == null || sortBy.isBlank() ? SORT_CREATED_AT : sortBy;
        keyword = keyword == null ? "" : keyword.trim();
        tag = tag == null ? "" : tag.trim();
    }

    public static ArticleQuery firstPage() {
        return new ArticleQuery("", null, null, "", null, 1, 20, SORT_CREATED_AT, true);
    }

    public ArticleQuery withStatus(ArticleStatus nextStatus) {
        return new ArticleQuery(keyword, authorId, categoryId, tag, nextStatus, page, pageSize, sortBy, descending);
    }

    public int offset() {
        return (page - 1) * pageSize;
    }
}
