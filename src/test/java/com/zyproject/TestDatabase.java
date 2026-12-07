package com.zyproject;

import com.zaxxer.hikari.HikariDataSource;
import com.zyproject.config.AppConfig;
import com.zyproject.db.Database;
import com.zyproject.domain.Article;
import com.zyproject.domain.ArticleStatus;
import com.zyproject.domain.Role;
import com.zyproject.domain.User;
import com.zyproject.jdbc.JdbcArticleRepository;
import com.zyproject.jdbc.JdbcCategoryRepository;
import com.zyproject.jdbc.JdbcCommentRepository;
import com.zyproject.jdbc.JdbcLikeRepository;
import com.zyproject.jdbc.JdbcReviewEventRepository;
import com.zyproject.jdbc.JdbcTagRepository;
import com.zyproject.jdbc.JdbcUserRepository;
import com.zyproject.repository.ArticleRepository;
import com.zyproject.repository.CategoryRepository;
import com.zyproject.repository.CommentRepository;
import com.zyproject.repository.LikeRepository;
import com.zyproject.repository.ReviewEventRepository;
import com.zyproject.repository.TagRepository;
import com.zyproject.repository.UserRepository;
import com.zyproject.security.PasswordHasher;
import org.testcontainers.mysql.MySQLContainer;

import javax.sql.DataSource;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class TestDatabase {
    public static final String PASSWORD = "integration-test-password";

    private static final PasswordHasher HASHER = new PasswordHasher(4);
    private static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4")
            .withUrlParam("useSSL", "false")
            .withUrlParam("allowPublicKeyRetrieval", "true")
            // What production's URL says too: without it every time read back is shifted by this machine's zone.
            .withUrlParam("serverTimezone", "UTC");
    private static volatile HikariDataSource dataSource;

    private TestDatabase() {
    }

    /** Starts the container and migrates the empty database the first time a test asks for it. */
    public static DataSource dataSource() {
        HikariDataSource pool = dataSource;
        if (pool == null) {
            synchronized (TestDatabase.class) {
                pool = dataSource;
                if (pool == null) {
                    pool = start();
                    dataSource = pool;
                }
            }
        }
        return pool;
    }

    public static UserRepository users() {
        return new JdbcUserRepository(dataSource());
    }

    /**
     * What a program reads about the database of the tests, name and value of each system property, for a test
     * that starts a program the way it is started outside the tests. It says nothing about a database until the
     * first test has asked for one.
     */
    public static Map<String, String> databaseProperties() {
        dataSource();
        Map<String, String> properties = new HashMap<>();
        properties.put("blog.db.url", MYSQL.getJdbcUrl());
        properties.put("blog.db.user", MYSQL.getUsername());
        properties.put("blog.db.password", MYSQL.getPassword());
        return properties;
    }

    public static ArticleRepository articles() {
        return new JdbcArticleRepository(dataSource());
    }

    public static CommentRepository comments() {
        return new JdbcCommentRepository(dataSource());
    }

    public static LikeRepository likes() {
        return new JdbcLikeRepository(dataSource());
    }

    public static ReviewEventRepository reviewEvents() {
        return new JdbcReviewEventRepository(dataSource());
    }

    public static CategoryRepository categories() {
        return new JdbcCategoryRepository(dataSource());
    }

    public static TagRepository tags() {
        return new JdbcTagRepository(dataSource());
    }

    public static User newUser(Role role) {
        String username = "it-" + role.name().toLowerCase(Locale.ROOT) + "-" + UUID.randomUUID();
        return users().create(username, HASHER.hash(PASSWORD), role);
    }

    public static Article newArticle(User author) {
        return articles().save(new Article(0, author.id(), "Integration test article", "Body",
                ArticleStatus.PUBLISHED, null, Set.of(), null, null));
    }

    private static HikariDataSource start() {
        MYSQL.start();
        HikariDataSource pool = Database.createDataSource(new AppConfig(MYSQL.getJdbcUrl(), MYSQL.getUsername(),
                MYSQL.getPassword(), "flatlaf-light", 5, 1));
        try {
            Database.migrate(pool);
        } catch (RuntimeException failure) {
            pool.close();
            throw failure;
        }
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            pool.close();
            MYSQL.stop();
        }, "test-database-shutdown"));
        return pool;
    }
}
