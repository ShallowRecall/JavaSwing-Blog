package com.zyproject.jdbc;

import com.zyproject.domain.Article;
import com.zyproject.domain.ArticleQuery;
import com.zyproject.domain.ArticleStatus;
import com.zyproject.domain.Category;
import com.zyproject.domain.PageResult;
import com.zyproject.domain.Tag;
import com.zyproject.repository.ArticleRepository;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.sql.Types;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public final class JdbcArticleRepository implements ArticleRepository {
    /** Every join here is one-to-one, so paging this select pages articles. Tags are loaded separately. */
    private static final String BASE_SELECT = "select a.id, a.author_id, u.username as author_name, a.title, a.content, "
            + "a.status, a.created_at, a.updated_at, c.id as category_id, c.name as category_name, "
            + "c.alias as category_alias, c.description as category_description "
            + "from articles a left join users u on u.id=a.author_id left join categories c on c.id=a.category_id";
    private static final String SELECT_BY_ID = BASE_SELECT + " where a.id=?";
    /** When an article was published: its first approval, or its creation when nothing ever approved it. */
    private static final String PUBLISH_TIME = publishTime("a");
    private static final String INSERT = "insert into articles(author_id, category_id, title, content, status, "
            + "created_at, updated_at) values (?, ?, ?, ?, ?, current_timestamp, current_timestamp)";
    private static final String UPDATE = "update articles set category_id=?, title=?, content=?, status=?, "
            + "updated_at=current_timestamp where id=?";
    private static final String UPDATE_STATUS = "update articles set status=?, updated_at=current_timestamp "
            + "where id=? and status=?";
    private static final String DELETE_TAGS = "delete from article_tags where article_id=?";
    private static final String INSERT_TAG = "insert into article_tags(article_id, tag_id) values (?, ?)";

    private final DataSource dataSource;

    public JdbcArticleRepository(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Override
    public Optional<Article> findById(long id) {
        try (Connection connection = JdbcSupport.connection(dataSource)) {
            return select(SELECT_BY_ID, connection, id).values().stream().findFirst().map(ArticleRow::build);
        } catch (SQLException e) {
            throw JdbcSupport.failure("find article", e);
        }
    }

    @Override
    public PageResult<Article> search(ArticleQuery query) {
        List<Object> args = new ArrayList<>();
        String where = where(query, args);
        String direction = query.descending() ? " desc" : " asc";
        String listSql = BASE_SELECT + where + " order by " + safeOrder(query.sortBy()) + direction
                + ", a.id" + direction + " limit ? offset ?";
        String countSql = "select count(*) from articles a" + where;
        try (Connection connection = JdbcSupport.connection(dataSource);
             PreparedStatement listStatement = connection.prepareStatement(listSql);
             PreparedStatement countStatement = connection.prepareStatement(countSql)) {
            bind(listStatement, args);
            listStatement.setInt(args.size() + 1, query.pageSize());
            listStatement.setInt(args.size() + 2, query.offset());
            bind(countStatement, args);
            long total;
            try (ResultSet countRs = countStatement.executeQuery()) {
                countRs.next();
                total = countRs.getLong(1);
            }
            Map<Long, ArticleRow> rows = new LinkedHashMap<>();
            try (ResultSet rs = listStatement.executeQuery()) {
                while (rs.next()) {
                    rows.computeIfAbsent(rs.getLong("id"), ignored -> new ArticleRow(rs));
                }
            }
            loadTags(connection, rows.values());
            List<Article> page = new ArrayList<>();
            for (ArticleRow row : rows.values()) {
                page.add(row.build());
            }
            return new PageResult<>(page, total, query.page(), query.pageSize());
        } catch (SQLException e) {
            throw JdbcSupport.failure("search articles", e);
        }
    }

    @Override
    public Optional<Article> findNeighbour(long articleId, boolean newer) {
        // The given article is read in the same statement: when it is missing or not published, its subquery
        // returns no row, the row comparison is then unknown, and nothing is selected.
        String comparison = newer ? ">" : "<";
        String direction = newer ? " asc" : " desc";
        String sql = BASE_SELECT + " where a.status=? and (" + PUBLISH_TIME + ", a.id) " + comparison
                + " (select " + publishTime("g") + ", g.id from articles g where g.id=? and g.status=?)"
                + " order by " + PUBLISH_TIME + direction + ", a.id" + direction + " limit 1";
        String published = ArticleStatus.PUBLISHED.name();
        try (Connection connection = JdbcSupport.connection(dataSource)) {
            return select(sql, connection, published, articleId, published).values().stream().findFirst()
                    .map(ArticleRow::build);
        } catch (SQLException e) {
            throw JdbcSupport.failure("find neighbouring article", e);
        }
    }

    @Override
    public Article save(Article article) {
        return JdbcSupport.inTransaction(dataSource, "save article", connection -> {
            long id;
            try (PreparedStatement statement = connection.prepareStatement(INSERT, Statement.RETURN_GENERATED_KEYS)) {
                statement.setLong(1, article.authorId());
                setCategory(statement, 2, article.category());
                statement.setString(3, article.title());
                statement.setString(4, article.content());
                statement.setString(5, article.status().name());
                statement.executeUpdate();
                try (ResultSet keys = statement.getGeneratedKeys()) {
                    if (!keys.next()) {
                        throw new IllegalStateException("Database did not return an article id");
                    }
                    id = keys.getLong(1);
                }
            }
            replaceTags(connection, id, article.tags());
            return select(SELECT_BY_ID, connection, id).values().iterator().next().build();
        });
    }

    @Override
    public boolean update(Article article) {
        boolean updated = JdbcSupport.inTransaction(dataSource, "update article", connection -> {
            boolean changed;
            try (PreparedStatement statement = connection.prepareStatement(UPDATE)) {
                setCategory(statement, 1, article.category());
                statement.setString(2, article.title());
                statement.setString(3, article.content());
                statement.setString(4, article.status().name());
                statement.setLong(5, article.id());
                changed = statement.executeUpdate() == 1;
            }
            if (changed) {
                replaceTags(connection, article.id(), article.tags());
            }
            return changed;
        });
        return updated;
    }

    @Override
    public boolean updateStatus(long articleId, ArticleStatus expected, ArticleStatus next) {
        try (Connection connection = JdbcSupport.connection(dataSource);
             PreparedStatement statement = connection.prepareStatement(UPDATE_STATUS)) {
            statement.setString(1, next.name());
            statement.setLong(2, articleId);
            statement.setString(3, expected.name());
            return statement.executeUpdate() == 1;
        } catch (SQLException e) {
            throw JdbcSupport.failure("update article status", e);
        }
    }

    /**
     * Reads the articles of a select that starts with {@link #BASE_SELECT}, including their tags, on the caller's
     * connection.
     */
    private static Map<Long, ArticleRow> select(String sql, Connection connection, Object... args)
            throws SQLException {
        Map<Long, ArticleRow> rows = new LinkedHashMap<>();
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            bind(statement, List.of(args));
            try (ResultSet rs = statement.executeQuery()) {
                while (rs.next()) {
                    rows.computeIfAbsent(rs.getLong("id"), ignored -> new ArticleRow(rs));
                }
            }
        }
        loadTags(connection, rows.values());
        return rows;
    }

    private static String where(ArticleQuery query, List<Object> args) {
        StringBuilder where = new StringBuilder(" where 1=1");
        if (!query.keyword().isBlank()) {
            where.append(" and (lower(a.title) like ? escape '!' or lower(a.content) like ? escape '!')");
            String keyword = "%" + escapeLike(query.keyword().toLowerCase()) + "%";
            args.add(keyword);
            args.add(keyword);
        }
        if (query.authorId() != null) {
            where.append(" and a.author_id=?");
            args.add(query.authorId());
        }
        if (query.categoryId() != null) {
            where.append(" and a.category_id=?");
            args.add(query.categoryId());
        }
        if (!query.tag().isBlank()) {
            where.append(" and exists (select 1 from article_tags at join tags t on t.id=at.tag_id "
                    + "where at.article_id=a.id and (t.name=? or t.alias=?))");
            args.add(query.tag());
            args.add(query.tag());
        }
        if (query.status() != null) {
            where.append(" and a.status=?");
            args.add(query.status().name());
        }
        return where.toString();
    }

    /** "!" is the LIKE escape character, so typed wildcards are matched literally. */
    private static String escapeLike(String value) {
        return value.replace("!", "!!").replace("%", "!%").replace("_", "!_");
    }

    private static String safeOrder(String requested) {
        return switch (requested) {
            case ArticleQuery.SORT_TITLE -> "a.title";
            case ArticleQuery.SORT_UPDATED_AT -> "a.updated_at";
            case ArticleQuery.SORT_STATUS -> "a.status";
            case ArticleQuery.SORT_PUBLISHED -> PUBLISH_TIME;
            default -> "a.created_at";
        };
    }

    /** The time an article was published, for a select that names the articles table with the given alias. */
    private static String publishTime(String alias) {
        return "coalesce((select min(e.created_at) from article_review_events e where e.article_id = " + alias
                + ".id and e.decision = 'APPROVED'), " + alias + ".created_at)";
    }

    private static void bind(PreparedStatement statement, List<Object> args) throws SQLException {
        for (int i = 0; i < args.size(); i++) {
            statement.setObject(i + 1, args.get(i));
        }
    }

    private static void setCategory(PreparedStatement statement, int index, Category category) throws SQLException {
        if (category == null) {
            statement.setNull(index, Types.BIGINT);
        } else {
            statement.setLong(index, category.id());
        }
    }

    private static void replaceTags(Connection connection, long articleId, Set<Tag> tags) throws SQLException {
        try (PreparedStatement delete = connection.prepareStatement(DELETE_TAGS)) {
            delete.setLong(1, articleId);
            delete.executeUpdate();
        }
        if (tags.isEmpty()) {
            return;
        }
        try (PreparedStatement insert = connection.prepareStatement(INSERT_TAG)) {
            for (Tag tag : tags) {
                insert.setLong(1, articleId);
                insert.setLong(2, tag.id());
                insert.addBatch();
            }
            insert.executeBatch();
        }
    }

    private static void loadTags(Connection connection, Collection<ArticleRow> rows) throws SQLException {
        if (rows.isEmpty()) {
            return;
        }
        String placeholders = String.join(",", Collections.nCopies(rows.size(), "?"));
        String sql = "select at.article_id, t.id, t.name, t.alias, t.description from article_tags at "
                + "join tags t on t.id=at.tag_id where at.article_id in (" + placeholders + ") order by t.id";
        Map<Long, ArticleRow> byId = new LinkedHashMap<>();
        for (ArticleRow row : rows) {
            byId.put(row.article.id(), row);
        }
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            int index = 1;
            for (ArticleRow row : rows) {
                statement.setLong(index++, row.article.id());
            }
            try (ResultSet rs = statement.executeQuery()) {
                while (rs.next()) {
                    byId.get(rs.getLong("article_id")).tags.add(new Tag(rs.getLong("id"), rs.getString("name"),
                            rs.getString("alias"), rs.getString("description")));
                }
            }
        }
    }

    private static final class ArticleRow {
        private final Article article;
        private final Set<Tag> tags = new LinkedHashSet<>();

        private ArticleRow(ResultSet rs) {
            try {
                long categoryId = rs.getLong("category_id");
                Category category = rs.wasNull() ? null : new Category(categoryId, rs.getString("category_name"),
                        rs.getString("category_alias"), rs.getString("category_description"));
                Timestamp created = rs.getTimestamp("created_at");
                Timestamp updated = rs.getTimestamp("updated_at");
                article = new Article(rs.getLong("id"), rs.getLong("author_id"), rs.getString("author_name"),
                        rs.getString("title"), rs.getString("content"), ArticleStatus.valueOf(rs.getString("status")),
                        category, null, created == null ? null : created.toInstant(),
                        updated == null ? null : updated.toInstant());
            } catch (SQLException e) {
                throw JdbcSupport.failure("read article", e);
            }
        }

        private Article build() {
            return new Article(article.id(), article.authorId(), article.authorName(), article.title(),
                    article.content(), article.status(), article.category(), tags, article.createdAt(),
                    article.updatedAt());
        }
    }
}
