package com.zyproject.jdbc;

import com.zyproject.repository.LimitRepository;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;

public final class JdbcLimitRepository implements LimitRepository {
    /** The count is assigned before the time it runs out, because each assignment sees the ones made before it. */
    private static final String COUNT_USE = "insert into site_limits(name, expires_at, uses) values (?, ?, 1) as fresh "
            + "on duplicate key update uses=if(site_limits.expires_at>?, site_limits.uses+1, 1), "
            + "expires_at=if(site_limits.expires_at>?, site_limits.expires_at, fresh.expires_at)";
    private static final String SELECT_USES = "select uses from site_limits where name=?";
    private static final String DELETE_EXPIRED = "delete from site_limits where expires_at<=?";

    private final DataSource dataSource;

    public JdbcLimitRepository(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Override
    public int countUse(String key, Instant now, Instant windowEnds) {
        // One transaction, so that the row stays locked until the count this use brought about has been read back.
        return JdbcSupport.inTransaction(dataSource, "count a use", connection -> {
            try (PreparedStatement statement = connection.prepareStatement(COUNT_USE)) {
                statement.setString(1, key);
                statement.setTimestamp(2, Timestamp.from(windowEnds));
                statement.setTimestamp(3, Timestamp.from(now));
                statement.setTimestamp(4, Timestamp.from(now));
                statement.executeUpdate();
            }
            try (PreparedStatement statement = connection.prepareStatement(SELECT_USES)) {
                statement.setString(1, key);
                try (ResultSet rs = statement.executeQuery()) {
                    rs.next();
                    return rs.getInt("uses");
                }
            }
        });
    }

    @Override
    public void forgetExpired(Instant now) {
        try (Connection connection = JdbcSupport.connection(dataSource);
             PreparedStatement statement = connection.prepareStatement(DELETE_EXPIRED)) {
            statement.setTimestamp(1, Timestamp.from(now));
            statement.executeUpdate();
        } catch (SQLException e) {
            throw JdbcSupport.failure("forget counts that have run out", e);
        }
    }
}
