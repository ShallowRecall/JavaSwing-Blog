package com.zyproject.domain;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ArticleQueryTest {
    @Test
    void clampsPagingAndCalculatesOffset() {
        ArticleQuery query = new ArticleQuery(" Java ", null, null, null, null, 0, 500, null, true);

        assertEquals("Java", query.keyword());
        assertEquals(1, query.page());
        assertEquals(100, query.pageSize());
        assertEquals(0, query.offset());
        assertEquals("created_at", query.sortBy());
    }

    @Test
    void calculatesTotalPagesWithAtLeastOnePage() {
        assertEquals(3, new PageResult<>(java.util.List.of(1), 21, 1, 10).totalPages());
        assertEquals(1, new PageResult<>(java.util.List.of(), 0, 1, 10).totalPages());
    }

    @Test
    void aHugePageNumberIsCappedSoItsOffsetFitsAnInt() {
        ArticleQuery query = new ArticleQuery("", null, null, null, null, Integer.MAX_VALUE, 100, null, true);

        assertEquals(1_000_000, query.page());
        assertEquals(99_999_900, query.offset());
    }

    @Test
    void withStatusKeepsEveryOtherFilter() {
        ArticleQuery own = new ArticleQuery("Java", 7L, 2L, "spring", null, 3, 10, "title", false);

        ArticleQuery published = own.withStatus(ArticleStatus.PUBLISHED);

        assertEquals(ArticleStatus.PUBLISHED, published.status());
        assertEquals("Java", published.keyword());
        assertEquals(7L, published.authorId());
        assertEquals(3, published.page());
    }

    @Test
    void aQueryCanBeOrderedByTheTimeTheArticleWasPublished() {
        ArticleQuery published = new ArticleQuery("", 7L, null, "", null, 2, 10, ArticleQuery.SORT_PUBLISHED, true)
                .withStatus(ArticleStatus.PUBLISHED);

        assertEquals("published", published.sortBy());
        assertTrue(published.descending());
        assertEquals(ArticleStatus.PUBLISHED, published.status());
        assertEquals(2, published.page());
    }

    @Test
    void aBlankSortNameMeansTheTimeTheArticleWasCreated() {
        assertEquals("created_at", new ArticleQuery("", null, null, "", null, 1, 10, " ", true).sortBy());
        assertEquals("created_at", ArticleQuery.firstPage().sortBy());
    }
}
