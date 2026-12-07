package com.zyproject.site;

import com.zyproject.domain.Article;
import com.zyproject.domain.ArticleQuery;
import com.zyproject.domain.ArticleStatus;
import com.zyproject.domain.Category;
import com.zyproject.domain.Comment;
import com.zyproject.domain.PageResult;
import com.zyproject.domain.Role;
import com.zyproject.domain.Tag;
import com.zyproject.domain.User;
import com.zyproject.repository.ArticleRepository;
import com.zyproject.repository.CommentRepository;
import com.zyproject.repository.DataAccessException;
import com.zyproject.repository.LikeRepository;
import com.zyproject.repository.UserRepository;

import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** In-memory repositories for the site's tests: they answer what the pages ask for and remember the last query. */
final class SiteFakes {
    private SiteFakes() {
    }

    static final class Articles implements ArticleRepository {
        final Map<Long, Article> rows = new LinkedHashMap<>();
        ArticleQuery lastQuery;
        RuntimeException failure;

        long add(ArticleStatus status, String title, String content, Category category, Instant updated, Tag... tags) {
            long id = rows.size() + 1L;
            rows.put(id, new Article(id, 1, "作者", title, content, status, category, Set.of(tags),
                    updated.minusSeconds(3_600), updated));
            return id;
        }

        @Override
        public Optional<Article> findById(long id) {
            failIfAsked();
            return Optional.ofNullable(rows.get(id));
        }

        @Override
        public PageResult<Article> search(ArticleQuery query) {
            failIfAsked();
            lastQuery = query;
            Comparator<Article> order = switch (query.sortBy()) {
                case "title" -> Comparator.comparing(Article::title);
                case "updated_at" -> Comparator.comparing(Article::updatedAt);
                default -> Comparator.comparing(Article::createdAt);
            };
            if (query.descending()) {
                order = order.reversed();
            }
            List<Article> found = rows.values().stream()
                    .filter(a -> query.status() == null || a.status() == query.status())
                    .filter(a -> query.categoryId() == null
                            || (a.category() != null && a.category().id() == query.categoryId()))
                    .filter(a -> query.tag().isBlank() || a.tags().stream()
                            .anyMatch(t -> query.tag().equals(t.name()) || query.tag().equals(t.alias())))
                    .filter(a -> query.keyword().isBlank() || (a.title() + a.content()).toLowerCase(Locale.ROOT)
                            .contains(query.keyword().toLowerCase(Locale.ROOT)))
                    .sorted(order).toList();
            int from = (int) Math.min(query.offset(), found.size());
            int to = Math.min(from + query.pageSize(), found.size());
            return new PageResult<>(found.subList(from, to), found.size(), query.page(), query.pageSize());
        }

        @Override
        public Article save(Article article) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean update(Article article) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean updateStatus(long articleId, ArticleStatus expected, ArticleStatus next) {
            throw new UnsupportedOperationException();
        }

        private void failIfAsked() {
            if (failure != null) {
                throw failure;
            }
        }
    }

    static final class Comments implements CommentRepository {
        private final List<Comment> rows = new ArrayList<>();

        void add(long articleId, String author, String content) {
            rows.add(new Comment(rows.size() + 1L, articleId, 7, author, content, Instant.EPOCH));
        }

        @Override
        public List<Comment> findByArticleId(long articleId) {
            return rows.stream().filter(comment -> comment.articleId() == articleId).toList();
        }

        /** Keeps what was sent under the name of the reader who sent it, and stamps it with the start of 1970. */
        @Override
        public Comment save(Comment comment) {
            Comment saved = new Comment(rows.size() + 1L, comment.articleId(), comment.authorId(),
                    comment.authorName(), comment.content(), Instant.EPOCH);
            rows.add(saved);
            return saved;
        }

        @Override
        public boolean delete(long commentId) {
            throw new UnsupportedOperationException();
        }
    }

    /** Likes a test sets up by hand in {@link #counts}, and the ones readers of the test add and take back. */
    static final class Likes implements LikeRepository {
        final Map<Long, Long> counts = new HashMap<>();
        final Set<String> who = new HashSet<>();

        @Override
        public boolean exists(long articleId, long userId) {
            return who.contains(articleId + "/" + userId);
        }

        @Override
        public boolean add(long articleId, long userId) {
            return who.add(articleId + "/" + userId);
        }

        @Override
        public boolean remove(long articleId, long userId) {
            return who.remove(articleId + "/" + userId);
        }

        @Override
        public long count(long articleId) {
            return counts.getOrDefault(articleId, 0L)
                    + who.stream().filter(pair -> pair.startsWith(articleId + "/")).count();
        }
    }

    /** Accounts in memory. A name is refused a second time the way the unique key of the table refuses it. */
    static final class Users implements UserRepository {
        final Map<String, User> rows = new LinkedHashMap<>();

        @Override
        public Optional<User> findByUsername(String username) {
            return rows.values().stream().filter(user -> user.username().equalsIgnoreCase(username)).findFirst();
        }

        @Override
        public Optional<User> findById(long id) {
            return rows.values().stream().filter(user -> user.id() == id).findFirst();
        }

        @Override
        public User create(String username, String passwordHash, Role role) {
            if (findByUsername(username).isPresent()) {
                throw new DataAccessException("Database operation failed: create user",
                        new SQLException("Duplicate entry '" + username + "' for key 'uq_users_username'"));
            }
            User user = new User(rows.size() + 1L, username, passwordHash, Set.of(role), true);
            rows.put(username, user);
            return user;
        }

        void setEnabled(String username, boolean enabled) {
            User user = rows.get(username);
            rows.put(username, new User(user.id(), user.username(), user.passwordHash(), user.roles(), enabled));
        }
    }
}
