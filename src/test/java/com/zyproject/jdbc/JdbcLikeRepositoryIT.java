package com.zyproject.jdbc;

import com.zyproject.TestDatabase;
import com.zyproject.domain.Article;
import com.zyproject.domain.Role;
import com.zyproject.domain.User;
import com.zyproject.repository.LikeRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@EnabledIfSystemProperty(named = "blog.it", matches = "true", disabledReason = "Set -Dblog.it=true to run database integration tests; Docker is required")
class JdbcLikeRepositoryIT {
    private final LikeRepository likes = TestDatabase.likes();

    @Test
    void likeCanBeAddedCountedAndRemoved() {
        Article article = TestDatabase.newArticle(TestDatabase.newUser(Role.AUTHOR));
        User fan = TestDatabase.newUser(Role.READER);
        User anotherFan = TestDatabase.newUser(Role.READER);

        assertFalse(likes.exists(article.id(), fan.id()));
        assertEquals(0, likes.count(article.id()));

        assertTrue(likes.add(article.id(), fan.id()));

        assertTrue(likes.exists(article.id(), fan.id()));
        assertFalse(likes.exists(article.id(), anotherFan.id()));
        assertEquals(1, likes.count(article.id()));

        assertTrue(likes.add(article.id(), anotherFan.id()));
        assertEquals(2, likes.count(article.id()));

        assertTrue(likes.remove(article.id(), fan.id()));

        assertFalse(likes.exists(article.id(), fan.id()));
        assertTrue(likes.exists(article.id(), anotherFan.id()));
        assertEquals(1, likes.count(article.id()));
        assertFalse(likes.remove(article.id(), fan.id()));
    }

    @Test
    void likingTheSameArticleTwiceStillCountsOnce() {
        Article article = TestDatabase.newArticle(TestDatabase.newUser(Role.AUTHOR));
        User fan = TestDatabase.newUser(Role.READER);

        assertTrue(likes.add(article.id(), fan.id()));
        assertFalse(likes.add(article.id(), fan.id()));

        assertTrue(likes.exists(article.id(), fan.id()));
        assertEquals(1, likes.count(article.id()));
    }

    @Test
    void likesAreCountedPerArticle() {
        User author = TestDatabase.newUser(Role.AUTHOR);
        Article article = TestDatabase.newArticle(author);
        Article otherArticle = TestDatabase.newArticle(author);
        User fan = TestDatabase.newUser(Role.READER);

        likes.add(article.id(), fan.id());

        assertEquals(1, likes.count(article.id()));
        assertEquals(0, likes.count(otherArticle.id()));
        assertFalse(likes.exists(otherArticle.id(), fan.id()));
    }
}
