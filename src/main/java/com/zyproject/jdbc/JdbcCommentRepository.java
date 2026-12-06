package com.zyproject.jdbc;

import com.zyproject.domain.Comment;
import com.zyproject.repository.CommentRepository;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

public final class JdbcCommentRepository implements CommentRepository {
    private static final String INSERT = "insert into comments(article_id, author_id, content, created_at) "
            + "values (?, ?, ?, current_timestamp)";
    private static final String SELECT_BY_ARTICLE = "select c.id, c.article_id, c.author_id, "
            + "u.username as author_name, c.content, c.created_at from comments c "
            + "left join users u on u.id=c.author_id where c.article_id=? order by c.created_at, c.id";
    private static final String SELECT_CREATED_AT = "select created_at from comments where id=?";

    private final DataSource dataSource;

    public JdbcCommentRepository(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Override
    public Comment save(Comment comment) {
        try (Connection connection = JdbcSupport.connection(dataSource);
             PreparedStatement statement = connection.prepareStatement(INSERT, Statement.RETURN_GENERATED_KEYS)) {
            statement.setLong(1, comment.articleId());
            statement.setLong(2, comment.authorId());
            statement.setString(3, comment.content());
            statement.executeUpdate();
            long id;
            try (ResultSet keys = statement.getGeneratedKeys()) {
                if (!keys.next()) {
                    throw new IllegalStateException("Database did not return a comment id");
                }
                id = keys.getLong(1);
            }
            return new Comment(id, comment.articleId(), comment.authorId(), comment.authorName(),
                    comment.content(), createdAt(id, connection));
        } catch (SQLException e) {
            throw JdbcSupport.failure("save comment", e);
        }
    }

    /** The database clock stamps the row, so the returned comment reads the stored value instead of guessing it. */
    private static Instant createdAt(long id, Connection connection) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(SELECT_CREATED_AT)) {
            statement.setLong(1, id);
            try (ResultSet rs = statement.executeQuery()) {
                rs.next();
                return rs.getTimestamp(1).toInstant();
            }
        }
    }

    @Override
    public List<Comment> findByArticleId(long articleId) {
        List<Comment> result = new ArrayList<>();
        try (Connection connection = JdbcSupport.connection(dataSource);
             PreparedStatement statement = connection.prepareStatement(SELECT_BY_ARTICLE)) {
            statement.setLong(1, articleId);
            try (ResultSet rs = statement.executeQuery()) {
                while (rs.next()) {
                    Timestamp timestamp = rs.getTimestamp("created_at");
                    result.add(new Comment(rs.getLong("id"), rs.getLong("article_id"), rs.getLong("author_id"),
                            rs.getString("author_name"), rs.getString("content"),
                            timestamp == null ? null : timestamp.toInstant()));
                }
            }
            return result;
        } catch (SQLException e) {
            throw JdbcSupport.failure("list comments", e);
        }
    }

    @Override
    public boolean delete(long commentId) {
        String sql = "delete from comments where id=?";
        try (Connection connection = JdbcSupport.connection(dataSource);
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, commentId);
            return statement.executeUpdate() == 1;
        } catch (SQLException e) {
            throw JdbcSupport.failure("delete comment", e);
        }
    }
}
