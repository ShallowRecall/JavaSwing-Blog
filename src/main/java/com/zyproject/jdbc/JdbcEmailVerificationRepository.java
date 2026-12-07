package com.zyproject.jdbc;

import com.zyproject.repository.EmailVerificationRepository;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;

public final class JdbcEmailVerificationRepository implements EmailVerificationRepository {
    private static final String DELETE_OF_ACCOUNT = "delete from email_tokens where user_id=?";
    private static final String INSERT = "insert into email_tokens(token_hash, user_id, expires_at) "
            + "values (?, ?, ?)";
    private static final String LIVE_TOKEN = "select user_id from email_tokens where token_hash=? and expires_at>?";
    private static final String SELECT_LIVE = LIVE_TOKEN + " for update";
    private static final String CONFIRM = "update users set email_verified_at=? where id=? and email is not null";
    private static final String DELETE = "delete from email_tokens where token_hash=?";
    private static final String DELETE_EXPIRED = "delete from email_tokens where expires_at<=?";

    private final DataSource dataSource;

    public JdbcEmailVerificationRepository(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Override
    public void replace(String tokenHash, long userId, Instant expiresAt) {
        JdbcSupport.inTransaction(dataSource, "keep confirmation token", connection -> {
            try (PreparedStatement old = connection.prepareStatement(DELETE_OF_ACCOUNT);
                 PreparedStatement fresh = connection.prepareStatement(INSERT)) {
                old.setLong(1, userId);
                old.executeUpdate();
                fresh.setString(1, tokenHash);
                fresh.setLong(2, userId);
                fresh.setTimestamp(3, Timestamp.from(expiresAt));
                fresh.executeUpdate();
            }
            return null;
        });
    }

    @Override
    public Optional<Long> owner(String tokenHash, Instant now) {
        try (Connection connection = JdbcSupport.connection(dataSource);
             PreparedStatement statement = connection.prepareStatement(LIVE_TOKEN)) {
            statement.setString(1, tokenHash);
            statement.setTimestamp(2, Timestamp.from(now));
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next() ? Optional.of(rs.getLong("user_id")) : Optional.empty();
            }
        } catch (SQLException e) {
            throw JdbcSupport.failure("find confirmation token", e);
        }
    }

    @Override
    public Optional<Long> confirm(String tokenHash, Instant confirmedAt) {
        return JdbcSupport.inTransaction(dataSource, "confirm address", connection -> {
            Long userId = null;
            // Locked for the length of this step, so that a token sent twice confirms once.
            try (PreparedStatement lookup = connection.prepareStatement(SELECT_LIVE)) {
                lookup.setString(1, tokenHash);
                lookup.setTimestamp(2, Timestamp.from(confirmedAt));
                try (ResultSet rs = lookup.executeQuery()) {
                    if (rs.next()) {
                        userId = rs.getLong("user_id");
                    }
                }
            }
            if (userId == null) {
                return Optional.empty();
            }
            try (PreparedStatement confirmed = connection.prepareStatement(CONFIRM);
                 PreparedStatement used = connection.prepareStatement(DELETE)) {
                confirmed.setTimestamp(1, Timestamp.from(confirmedAt));
                confirmed.setLong(2, userId);
                confirmed.executeUpdate();
                used.setString(1, tokenHash);
                used.executeUpdate();
            }
            return Optional.of(userId);
        });
    }

    @Override
    public void deleteExpired(Instant now) {
        try (Connection connection = JdbcSupport.connection(dataSource);
             PreparedStatement statement = connection.prepareStatement(DELETE_EXPIRED)) {
            statement.setTimestamp(1, Timestamp.from(now));
            statement.executeUpdate();
        } catch (SQLException e) {
            throw JdbcSupport.failure("forget expired confirmation tokens", e);
        }
    }
}
