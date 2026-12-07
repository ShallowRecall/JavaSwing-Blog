package com.zyproject.jdbc;

import com.zyproject.repository.SessionRepository;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;

public final class JdbcSessionRepository implements SessionRepository {
    private static final String INSERT = "insert into site_sessions(token_hash, user_id, csrf, expires_at) "
            + "values (?, ?, ?, ?)";
    private static final String SELECT = "select user_id, csrf, expires_at from site_sessions where token_hash=?";
    private static final String DELETE = "delete from site_sessions where token_hash=?";
    private static final String DELETE_EXPIRED = "delete from site_sessions where expires_at<=?";

    private final DataSource dataSource;

    public JdbcSessionRepository(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Override
    public void save(String tokenHash, Entry entry) {
        try (Connection connection = JdbcSupport.connection(dataSource);
             PreparedStatement statement = connection.prepareStatement(INSERT)) {
            statement.setString(1, tokenHash);
            statement.setLong(2, entry.userId());
            statement.setString(3, entry.csrf());
            statement.setTimestamp(4, Timestamp.from(entry.until()));
            statement.executeUpdate();
        } catch (SQLException e) {
            throw JdbcSupport.failure("save session", e);
        }
    }

    @Override
    public Optional<Entry> find(String tokenHash) {
        try (Connection connection = JdbcSupport.connection(dataSource);
             PreparedStatement statement = connection.prepareStatement(SELECT)) {
            statement.setString(1, tokenHash);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next() ? Optional.of(new Entry(rs.getLong("user_id"), rs.getString("csrf"),
                        rs.getTimestamp("expires_at").toInstant())) : Optional.empty();
            }
        } catch (SQLException e) {
            throw JdbcSupport.failure("find session", e);
        }
    }

    @Override
    public boolean delete(String tokenHash) {
        try (Connection connection = JdbcSupport.connection(dataSource);
             PreparedStatement statement = connection.prepareStatement(DELETE)) {
            statement.setString(1, tokenHash);
            return statement.executeUpdate() == 1;
        } catch (SQLException e) {
            throw JdbcSupport.failure("end session", e);
        }
    }

    @Override
    public void deleteExpired(Instant now) {
        try (Connection connection = JdbcSupport.connection(dataSource);
             PreparedStatement statement = connection.prepareStatement(DELETE_EXPIRED)) {
            statement.setTimestamp(1, Timestamp.from(now));
            statement.executeUpdate();
        } catch (SQLException e) {
            throw JdbcSupport.failure("end expired sessions", e);
        }
    }
}
