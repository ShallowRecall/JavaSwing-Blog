package com.zyproject.jdbc;

import com.zyproject.repository.LikeRepository;

import javax.sql.DataSource;
import java.sql.SQLException;

public final class JdbcLikeRepository implements LikeRepository {
    private final DataSource dataSource;

    public JdbcLikeRepository(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Override
    public boolean exists(long articleId, long userId) {
        String sql = "select 1 from article_likes where article_id=? and user_id=?";
        try (var connection = JdbcSupport.connection(dataSource);
             var statement = connection.prepareStatement(sql)) {
            statement.setLong(1, articleId);
            statement.setLong(2, userId);
            try (var rs = statement.executeQuery()) {
                return rs.next();
            }
        } catch (SQLException e) {
            throw JdbcSupport.failure("check article like", e);
        }
    }

    @Override
    public boolean add(long articleId, long userId) {
        // "ignore" turns a second like into a zero-row insert instead of an error, so the result tells a new like
        // from a repeated one.
        String sql = "insert ignore into article_likes(article_id, user_id, created_at) "
                + "values (?, ?, current_timestamp)";
        try (var connection = JdbcSupport.connection(dataSource);
             var statement = connection.prepareStatement(sql)) {
            statement.setLong(1, articleId);
            statement.setLong(2, userId);
            return statement.executeUpdate() == 1;
        } catch (SQLException e) {
            throw JdbcSupport.failure("like article", e);
        }
    }

    @Override
    public boolean remove(long articleId, long userId) {
        String sql = "delete from article_likes where article_id=? and user_id=?";
        try (var connection = JdbcSupport.connection(dataSource);
             var statement = connection.prepareStatement(sql)) {
            statement.setLong(1, articleId);
            statement.setLong(2, userId);
            return statement.executeUpdate() == 1;
        } catch (SQLException e) {
            throw JdbcSupport.failure("unlike article", e);
        }
    }

    @Override
    public long count(long articleId) {
        String sql = "select count(*) from article_likes where article_id=?";
        try (var connection = JdbcSupport.connection(dataSource);
             var statement = connection.prepareStatement(sql)) {
            statement.setLong(1, articleId);
            try (var rs = statement.executeQuery()) {
                rs.next();
                return rs.getLong(1);
            }
        } catch (SQLException e) {
            throw JdbcSupport.failure("count article likes", e);
        }
    }
}
