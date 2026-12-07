package com.zyproject.site;

import com.zyproject.domain.Article;
import com.zyproject.domain.ArticleQuery;
import com.zyproject.domain.ArticleStatus;
import com.zyproject.domain.Category;
import com.zyproject.domain.Comment;
import com.zyproject.domain.PageResult;
import com.zyproject.domain.ReviewDecision;
import com.zyproject.domain.ReviewEvent;
import com.zyproject.domain.Role;
import com.zyproject.domain.Tag;
import com.zyproject.domain.User;
import com.zyproject.mail.MailSender;
import com.zyproject.repository.ArticleRepository;
import com.zyproject.repository.CommentRepository;
import com.zyproject.repository.DataAccessException;
import com.zyproject.repository.EmailVerificationRepository;
import com.zyproject.repository.LikeRepository;
import com.zyproject.repository.LimitRepository;
import com.zyproject.repository.ReviewEventRepository;
import com.zyproject.repository.SessionRepository;
import com.zyproject.repository.SessionRepository.Entry;
import com.zyproject.repository.UserRepository;

import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/** In-memory repositories for the site's tests: they answer what the pages ask for and remember the last query. */
final class SiteFakes {
    private SiteFakes() {
    }

    static final class Articles implements ArticleRepository {
        final Map<Long, Article> rows = new LinkedHashMap<>();
        ArticleQuery lastQuery;
        RuntimeException failure;
        /** The review log a test fills in, if any. Without one every article was published when it was created. */
        ReviewEvents log;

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
            Comparator<Article> order = (switch (query.sortBy()) {
                case "title" -> Comparator.comparing(Article::title);
                case "updated_at" -> Comparator.comparing(Article::updatedAt);
                case ArticleQuery.SORT_PUBLISHED -> Comparator.comparing(this::publishedAt);
                default -> Comparator.comparing(Article::createdAt);
            }).thenComparing(Article::id);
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
        public Optional<Article> findNeighbour(long articleId, boolean newer) {
            failIfAsked();
            Article given = rows.get(articleId);
            if (given == null || given.status() != ArticleStatus.PUBLISHED) {
                return Optional.empty();
            }
            List<Article> published = rows.values().stream().filter(a -> a.status() == ArticleStatus.PUBLISHED)
                    .sorted(Comparator.comparing(this::publishedAt).thenComparing(Article::id)).toList();
            int position = published.indexOf(given);
            int neighbour = newer ? position + 1 : position - 1;
            return neighbour < 0 || neighbour >= published.size() ? Optional.empty()
                    : Optional.of(published.get(neighbour));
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

        /** When an article was published: its first approval, or its creation when it was never approved. */
        Instant publishedAt(Article article) {
            return log == null ? article.createdAt()
                    : log.firstApprovals(List.of(article.id())).getOrDefault(article.id(), article.createdAt());
        }

        private void failIfAsked() {
            if (failure != null) {
                throw failure;
            }
        }
    }

    /** In-memory review log: a test adds each decision with the time the pages should show for it. */
    static final class ReviewEvents implements ReviewEventRepository {
        private final List<ReviewEvent> rows = new ArrayList<>();

        void add(long articleId, ReviewDecision decision, Instant createdAt) {
            rows.add(new ReviewEvent(rows.size() + 1L, articleId, 1, decision, "", createdAt));
        }

        @Override
        public boolean apply(ReviewEvent event, ArticleStatus expected, ArticleStatus next) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<ReviewEvent> findLatest(long articleId) {
            return rows.stream().filter(event -> event.articleId() == articleId)
                    .reduce((older, newest) -> newest);
        }

        @Override
        public Map<Long, Instant> firstApprovals(Collection<Long> articleIds) {
            Map<Long, Instant> first = new HashMap<>();
            for (Long articleId : articleIds) {
                rows.stream().filter(event -> event.articleId() == articleId
                        && event.decision() == ReviewDecision.APPROVED).map(ReviewEvent::createdAt)
                        .min(Comparator.naturalOrder()).ifPresent(time -> first.put(articleId, time));
            }
            return first;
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

    /** Sessions in memory, each kept under the hash of its token the way the table keeps it. */
    static final class Sessions implements SessionRepository {
        final Map<String, Entry> rows = new ConcurrentHashMap<>();

        @Override
        public void save(String tokenHash, Entry entry) {
            rows.put(tokenHash, entry);
        }

        @Override
        public Optional<Entry> find(String tokenHash) {
            return Optional.ofNullable(rows.get(tokenHash));
        }

        @Override
        public boolean delete(String tokenHash) {
            return rows.remove(tokenHash) != null;
        }

        @Override
        public void deleteExpired(Instant now) {
            rows.values().removeIf(entry -> !now.isBefore(entry.until()));
        }
    }

    /** Counts in memory: for each key its uses and the time its window ends. */
    static final class Limits implements LimitRepository {
        record Count(Instant until, int uses) {
        }

        final Map<String, Count> rows = new HashMap<>();

        @Override
        public synchronized int countUse(String key, Instant now, Instant windowEnds) {
            Count count = rows.get(key);
            if (count == null || !now.isBefore(count.until())) {
                count = new Count(windowEnds, 0);
            }
            count = new Count(count.until(), count.uses() + 1);
            rows.put(key, count);
            return count.uses();
        }

        @Override
        public synchronized void forgetExpired(Instant now) {
            rows.values().removeIf(count -> !now.isBefore(count.until()));
        }
    }

    /** Accounts in memory. A name or an address is refused a second time the way the table's keys refuse it. */
    static final class Users implements UserRepository {
        final Map<String, User> rows = new LinkedHashMap<>();

        @Override
        public Optional<User> findByUsername(String username) {
            return rows.values().stream().filter(user -> user.username().equalsIgnoreCase(username)).findFirst();
        }

        @Override
        public Optional<User> findByEmail(String email) {
            // The table tells addresses apart without regard to case.
            return rows.values().stream().filter(user -> email != null && user.email() != null
                    && user.email().equalsIgnoreCase(email)).findFirst();
        }

        @Override
        public Optional<User> findById(long id) {
            return rows.values().stream().filter(user -> user.id() == id).findFirst();
        }

        @Override
        public User create(String username, String passwordHash, Role role) {
            return create(username, passwordHash, role, null);
        }

        @Override
        public User create(String username, String passwordHash, Role role, String email) {
            if (findByUsername(username).isPresent()) {
                throw duplicate(username, "uq_users_username");
            }
            if (email != null && findByEmail(email).isPresent()) {
                throw duplicate(email, "uq_users_email");
            }
            User user = new User(rows.size() + 1L, username, passwordHash, Set.of(role), true, email, null);
            rows.put(username, user);
            return user;
        }

        /** What the database says when one of its unique keys refuses a value. */
        private static DataAccessException duplicate(String value, String key) {
            return new DataAccessException("Database operation failed: create user",
                    new SQLException("Duplicate entry '" + value + "' for key '" + key + "'"));
        }

        void setEnabled(String username, boolean enabled) {
            User user = rows.get(username);
            rows.put(username, replace(user, enabled, user.emailVerifiedAt()));
        }

        void setEmailVerifiedAt(String username, Instant confirmedAt) {
            User user = rows.get(username);
            rows.put(username, replace(user, user.enabled(), confirmedAt));
        }

        private static User replace(User user, boolean enabled, Instant confirmedAt) {
            return new User(user.id(), user.username(), user.passwordHash(), user.roles(), enabled, user.email(),
                    confirmedAt);
        }
    }

    /**
     * The links that confirm an address, in memory. It writes the confirmation into the accounts it is given,
     * as the database does in the same step.
     */
    static final class Verifications implements EmailVerificationRepository {
        record Pending(long userId, Instant until) {
        }

        private final Users users;
        final Map<String, Pending> rows = new HashMap<>();
        /** What looking a link up ends with instead, as when the database cannot be reached. */
        volatile RuntimeException failure;

        Verifications(Users users) {
            this.users = users;
        }

        @Override
        public synchronized void replace(String tokenHash, long userId, Instant expiresAt) {
            rows.values().removeIf(pending -> pending.userId() == userId);
            rows.put(tokenHash, new Pending(userId, expiresAt));
        }

        @Override
        public synchronized Optional<Long> owner(String tokenHash, Instant now) {
            if (failure != null) {
                throw failure;
            }
            Pending pending = rows.get(tokenHash);
            return pending == null || !now.isBefore(pending.until()) ? Optional.empty()
                    : Optional.of(pending.userId());
        }

        @Override
        public synchronized Optional<Long> confirm(String tokenHash, Instant confirmedAt) {
            Pending pending = rows.get(tokenHash);
            if (pending == null || !confirmedAt.isBefore(pending.until())) {
                return Optional.empty();
            }
            rows.remove(tokenHash);
            users.rows.values().stream().filter(user -> user.id() == pending.userId()).findFirst()
                    .ifPresent(user -> users.setEmailVerifiedAt(user.username(), confirmedAt));
            return Optional.of(pending.userId());
        }

        @Override
        public synchronized void deleteExpired(Instant now) {
            rows.values().removeIf(pending -> !now.isBefore(pending.until()));
        }
    }

    /** Keeps the letters the site hands over instead of sending them, so that a test can read them. */
    static final class Letters implements MailSender {
        record Letter(String to, String subject, String text) {
        }

        final List<Letter> sent = new CopyOnWriteArrayList<>();
        /** What handing a letter over ends with instead, as when the mail server cannot be reached. */
        volatile RuntimeException failure;

        @Override
        public void send(String to, String subject, String text) {
            RuntimeException trouble = failure;
            if (trouble != null) {
                throw trouble;
            }
            sent.add(new Letter(to, subject, text));
        }
    }
}
