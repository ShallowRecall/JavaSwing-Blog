package com.zyproject.service;

import com.zyproject.domain.Article;
import com.zyproject.domain.ArticleQuery;
import com.zyproject.domain.ArticleStatus;
import com.zyproject.domain.Role;
import com.zyproject.domain.User;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ArticleServiceTest {
    private static final User ADMIN = user(1, Role.ADMIN);
    private static final User AUTHOR = user(7, Role.AUTHOR);
    private static final User OTHER_AUTHOR = user(8, Role.AUTHOR);
    private static final User READER = user(4, Role.READER);

    @Test
    void readersOnlySeePublishedArticles() {
        RecordingArticles repository = new RecordingArticles();

        new ArticleService(repository).findPage(ArticleQuery.firstPage(), READER);

        assertEquals(ArticleStatus.PUBLISHED, repository.query.status());
    }

    @Test
    void authorsSeeEveryStateOfTheirOwnArticles() {
        RecordingArticles repository = new RecordingArticles();
        ArticleQuery ownArticles = new ArticleQuery("", AUTHOR.id(), null, "", null, 1, 20, null, true);

        new ArticleService(repository).findPage(ownArticles, AUTHOR);

        assertNull(repository.query.status());
        assertEquals(AUTHOR.id(), repository.query.authorId());
    }

    @Test
    void readersAskingForAnAuthorsArticlesStillOnlySeePublishedOnes() {
        RecordingArticles repository = new RecordingArticles();
        ArticleQuery foreignArticles = new ArticleQuery("", AUTHOR.id(), null, "", null, 1, 20, null, true);

        new ArticleService(repository).findPage(foreignArticles, READER);

        assertEquals(ArticleStatus.PUBLISHED, repository.query.status());
    }

    @Test
    void newArticlesAreSavedAsDraftsOfTheSignedInAuthor() {
        RecordingArticles repository = new RecordingArticles();
        Article input = new Article(0, 999, "标题", "内容", ArticleStatus.PUBLISHED, null, null, null, null);

        Article saved = new ArticleService(repository).save(AUTHOR, input);

        assertEquals(ArticleStatus.DRAFT, saved.status());
        assertEquals(AUTHOR.id(), saved.authorId());
    }

    @Test
    void visitorsOpenOnlyPublishedArticles() {
        RecordingArticles repository = new RecordingArticles();
        ArticleService service = new ArticleService(repository);

        repository.stored = stored(10, AUTHOR.id(), ArticleStatus.PUBLISHED);
        assertEquals(repository.stored, service.findPublished(10));

        for (ArticleStatus hidden : List.of(ArticleStatus.DRAFT, ArticleStatus.PENDING_REVIEW,
                ArticleStatus.OFFLINE)) {
            repository.stored = stored(10, AUTHOR.id(), hidden);
            assertThrows(NotFoundException.class, () -> service.findPublished(10));
        }
        assertThrows(NotFoundException.class, () -> service.findPublished(11));
    }

    @Test
    void authorCannotEditAnotherAuthorsArticle() {
        RecordingArticles repository = new RecordingArticles();
        repository.stored = stored(10, OTHER_AUTHOR.id(), ArticleStatus.DRAFT);

        assertThrows(AuthorizationException.class, () -> new ArticleService(repository).save(AUTHOR, edited(10)));

        assertFalse(repository.updated);
    }

    @Test
    void authorCannotEditPendingOrPublishedArticles() {
        for (ArticleStatus locked : List.of(ArticleStatus.PENDING_REVIEW, ArticleStatus.PUBLISHED)) {
            RecordingArticles repository = new RecordingArticles();
            repository.stored = stored(10, AUTHOR.id(), locked);

            assertThrows(BusinessRuleException.class, () -> new ArticleService(repository).save(AUTHOR, edited(10)));

            assertFalse(repository.updated);
        }
    }

    @Test
    void editingAnOfflineArticleTurnsItBackIntoADraft() {
        RecordingArticles repository = new RecordingArticles();
        repository.stored = stored(10, AUTHOR.id(), ArticleStatus.OFFLINE);

        Article saved = new ArticleService(repository).save(AUTHOR, edited(10));

        assertEquals(ArticleStatus.DRAFT, saved.status());
        assertEquals(AUTHOR.id(), saved.authorId());
    }

    @Test
    void administratorEditKeepsTheStoredStatus() {
        RecordingArticles repository = new RecordingArticles();
        repository.stored = stored(10, AUTHOR.id(), ArticleStatus.PUBLISHED);

        Article saved = new ArticleService(repository).save(ADMIN, edited(10));

        assertEquals(ArticleStatus.PUBLISHED, saved.status());
        assertEquals(AUTHOR.id(), saved.authorId());
    }

    @Test
    void onlyDraftsCanBeSubmitted() {
        RecordingArticles repository = new RecordingArticles();
        repository.stored = stored(10, AUTHOR.id(), ArticleStatus.PUBLISHED);
        ArticleService service = new ArticleService(repository);

        assertThrows(BusinessRuleException.class, () -> service.submitForReview(AUTHOR, 10));

        repository.stored = stored(10, AUTHOR.id(), ArticleStatus.DRAFT);
        service.submitForReview(AUTHOR, 10);
        assertEquals(ArticleStatus.DRAFT, repository.expectedStatus);
        assertEquals(ArticleStatus.PENDING_REVIEW, repository.stored.status());
    }

    @Test
    void aDraftThatChangedBeforeSubmissionIsReported() {
        RecordingArticles repository = new RecordingArticles();
        repository.stored = stored(10, AUTHOR.id(), ArticleStatus.DRAFT);
        repository.statusUpdateResult = false;

        BusinessRuleException failure = assertThrows(BusinessRuleException.class,
                () -> new ArticleService(repository).submitForReview(AUTHOR, 10));

        assertEquals("文章状态已变更，请刷新后重试", failure.getMessage());
        assertEquals(ArticleStatus.DRAFT, repository.stored.status());
    }

    @Test
    void onlyTheAuthorOrAnAdministratorSubmitsADraft() {
        RecordingArticles repository = new RecordingArticles();
        repository.stored = stored(10, AUTHOR.id(), ArticleStatus.DRAFT);
        ArticleService service = new ArticleService(repository);

        assertThrows(AuthorizationException.class, () -> service.submitForReview(OTHER_AUTHOR, 10));
        assertThrows(AuthorizationException.class, () -> service.submitForReview(READER, 10));
        service.submitForReview(ADMIN, 10);
        assertEquals(ArticleStatus.PENDING_REVIEW, repository.stored.status());
    }

    @Test
    void canEditAndCanSubmitMirrorTheWorkflowRules() {
        ArticleService service = new ArticleService(new RecordingArticles());
        Article ownDraft = stored(10, AUTHOR.id(), ArticleStatus.DRAFT);
        Article ownOffline = stored(11, AUTHOR.id(), ArticleStatus.OFFLINE);
        Article ownPending = stored(12, AUTHOR.id(), ArticleStatus.PENDING_REVIEW);
        Article ownPublished = stored(13, AUTHOR.id(), ArticleStatus.PUBLISHED);
        Article foreignDraft = stored(14, OTHER_AUTHOR.id(), ArticleStatus.DRAFT);

        assertTrue(service.canEdit(AUTHOR, ownDraft));
        assertTrue(service.canEdit(AUTHOR, ownOffline));
        assertFalse(service.canEdit(AUTHOR, ownPending));
        assertFalse(service.canEdit(AUTHOR, ownPublished));
        assertFalse(service.canEdit(AUTHOR, foreignDraft));
        assertFalse(service.canEdit(READER, ownDraft));
        assertTrue(service.canEdit(ADMIN, ownPublished));

        assertTrue(service.canSubmit(AUTHOR, ownDraft));
        assertFalse(service.canSubmit(AUTHOR, ownOffline));
        assertFalse(service.canSubmit(AUTHOR, foreignDraft));
        assertTrue(service.canSubmit(ADMIN, foreignDraft));
    }

    @Test
    void unknownArticlesAreReportedAsMissing() {
        ArticleService service = new ArticleService(new RecordingArticles());

        assertThrows(NotFoundException.class, () -> service.save(AUTHOR, edited(42)));
        assertThrows(NotFoundException.class, () -> service.submitForReview(AUTHOR, 42));
    }

    private static User user(long id, Role role) {
        return new User(id, "user" + id, "hash", EnumSet.of(role), true);
    }

    private static Article stored(long id, long authorId, ArticleStatus status) {
        return new Article(id, authorId, "标题", "内容", status, null, null, null, null);
    }

    private static Article edited(long id) {
        return new Article(id, 0, "新标题", "新内容", null, null, null, null, null);
    }
}
