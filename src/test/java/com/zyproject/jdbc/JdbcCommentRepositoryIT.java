package com.zyproject.jdbc;

import com.zyproject.TestDatabase;
import com.zyproject.domain.Article;
import com.zyproject.domain.Comment;
import com.zyproject.domain.Role;
import com.zyproject.domain.User;
import com.zyproject.repository.CommentRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@EnabledIfSystemProperty(named = "blog.it", matches = "true", disabledReason = "Set -Dblog.it=true to run database integration tests; Docker is required")
class JdbcCommentRepositoryIT {
    private final CommentRepository comments = TestDatabase.comments();

    @Test
    void savedCommentIsListedWithItsAuthorsName() {
        User author = TestDatabase.newUser(Role.AUTHOR);
        User commenter = TestDatabase.newUser(Role.READER);
        Article article = TestDatabase.newArticle(author);

        Comment saved = comments.save(new Comment(0, article.id(), commenter.id(), "写得不错 👍", null));
        List<Comment> listed = comments.findByArticleId(article.id());

        assertTrue(saved.id() > 0);
        assertEquals(1, listed.size());
        Comment loaded = listed.get(0);
        assertEquals(saved.id(), loaded.id());
        assertEquals(loaded.createdAt(), saved.createdAt());
        assertEquals(article.id(), loaded.articleId());
        assertEquals(commenter.id(), loaded.authorId());
        assertEquals(commenter.username(), loaded.authorName());
        assertEquals("写得不错 👍", loaded.content());
        assertNotNull(loaded.createdAt());
    }

    @Test
    void commentsAreListedPerArticleInPostingOrder() {
        User author = TestDatabase.newUser(Role.AUTHOR);
        User firstCommenter = TestDatabase.newUser(Role.READER);
        User secondCommenter = TestDatabase.newUser(Role.READER);
        Article article = TestDatabase.newArticle(author);
        Article otherArticle = TestDatabase.newArticle(author);

        Comment first = comments.save(new Comment(0, article.id(), firstCommenter.id(), "First", null));
        comments.save(new Comment(0, otherArticle.id(), secondCommenter.id(), "Belongs to the other article", null));
        Comment last = comments.save(new Comment(0, article.id(), secondCommenter.id(), "Last", null));

        assertEquals(List.of(first.id(), last.id()),
                comments.findByArticleId(article.id()).stream().map(Comment::id).toList());
    }

    @Test
    void deletedCommentIsNoLongerListed() {
        User author = TestDatabase.newUser(Role.AUTHOR);
        User commenter = TestDatabase.newUser(Role.READER);
        Article article = TestDatabase.newArticle(author);
        Comment saved = comments.save(new Comment(0, article.id(), commenter.id(), "To be deleted", null));

        assertTrue(comments.delete(saved.id()));

        assertTrue(comments.findByArticleId(article.id()).isEmpty());
        assertFalse(comments.delete(saved.id()));
    }
}
