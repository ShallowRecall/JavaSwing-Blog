package com.zyproject.site;

import com.zyproject.domain.Article;
import com.zyproject.domain.ArticleStatus;
import com.zyproject.domain.Category;
import com.zyproject.domain.ReviewDecision;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The in-memory stores answer the questions about publishing the way the database repositories do. */
class SiteFakesTest {
    private static final Category NOTES = new Category(1, "学习笔记", "学习", "关于学习的文章");
    private static final Instant MONDAY = Instant.parse("2026-12-07T08:00:00Z");

    @Test
    void neighboursAreThePublishedArticlesAroundOneInTheOrderOfTheirCreation() {
        SiteFakes.Articles articles = new SiteFakes.Articles();
        long oldest = articles.add(ArticleStatus.PUBLISHED, "最早", "内容", NOTES, MONDAY);
        articles.add(ArticleStatus.DRAFT, "草稿", "内容", NOTES, MONDAY.plusSeconds(60));
        articles.add(ArticleStatus.OFFLINE, "下线", "内容", NOTES, MONDAY.plusSeconds(120));
        long middle = articles.add(ArticleStatus.PUBLISHED, "居中", "内容", NOTES, MONDAY.plusSeconds(3_600));
        long newest = articles.add(ArticleStatus.PUBLISHED, "最新", "内容", NOTES, MONDAY.plusSeconds(7_200));

        assertEquals(middle, id(articles.findNeighbour(oldest, true)));
        assertEquals(newest, id(articles.findNeighbour(middle, true)));
        assertEquals(middle, id(articles.findNeighbour(newest, false)));
        assertEquals(oldest, id(articles.findNeighbour(middle, false)));
        assertTrue(articles.findNeighbour(newest, true).isEmpty());
        assertTrue(articles.findNeighbour(oldest, false).isEmpty());
    }

    @Test
    void anArticleThatIsNotPublishedHasNoNeighbour() {
        SiteFakes.Articles articles = new SiteFakes.Articles();
        long draft = articles.add(ArticleStatus.DRAFT, "草稿", "内容", NOTES, MONDAY);
        long offline = articles.add(ArticleStatus.OFFLINE, "下线", "内容", NOTES, MONDAY.plusSeconds(60));
        articles.add(ArticleStatus.PUBLISHED, "已发布", "内容", NOTES, MONDAY.plusSeconds(120));

        assertTrue(articles.findNeighbour(draft, true).isEmpty());
        assertTrue(articles.findNeighbour(draft, false).isEmpty());
        assertTrue(articles.findNeighbour(offline, true).isEmpty());
        assertTrue(articles.findNeighbour(offline, false).isEmpty());
        assertTrue(articles.findNeighbour(99, true).isEmpty());
        assertTrue(articles.findNeighbour(99, false).isEmpty());
    }

    @Test
    void aFailingStoreFailsTheNeighbourLookupLikeEveryOtherRead() {
        SiteFakes.Articles articles = new SiteFakes.Articles();
        articles.add(ArticleStatus.PUBLISHED, "已发布", "内容", NOTES, MONDAY);
        articles.failure = new IllegalStateException("database is down");

        assertThrows(IllegalStateException.class, () -> articles.findNeighbour(1, true));
    }

    @Test
    void firstApprovalsGivesTheEarliestApprovalOfEachRequestedArticle() {
        SiteFakes.ReviewEvents events = new SiteFakes.ReviewEvents();
        events.add(1, ReviewDecision.APPROVED, MONDAY);
        events.add(1, ReviewDecision.OFFLINE, MONDAY.plusSeconds(60));
        events.add(1, ReviewDecision.APPROVED, MONDAY.plusSeconds(180));
        events.add(2, ReviewDecision.SUBMITTED, MONDAY);
        events.add(2, ReviewDecision.REJECTED, MONDAY.plusSeconds(60));
        events.add(3, ReviewDecision.SUBMITTED, MONDAY);

        assertEquals(Map.of(1L, MONDAY),
                events.firstApprovals(List.of(1L, 2L, 3L, 4L, 1L)));
        assertEquals(Map.of(), events.firstApprovals(List.of()));
    }

    @Test
    void theLatestEventOfAnArticleIsTheLastOneAddedForIt() {
        SiteFakes.ReviewEvents events = new SiteFakes.ReviewEvents();
        events.add(1, ReviewDecision.APPROVED, MONDAY);
        events.add(2, ReviewDecision.REJECTED, MONDAY.plusSeconds(30));
        events.add(1, ReviewDecision.OFFLINE, MONDAY.plusSeconds(60));

        assertEquals(ReviewDecision.OFFLINE, events.findLatest(1).orElseThrow().decision());
        assertEquals(ReviewDecision.REJECTED, events.findLatest(2).orElseThrow().decision());
        assertTrue(events.findLatest(3).isEmpty());
    }

    private static long id(Optional<Article> article) {
        return article.orElseThrow().id();
    }
}
