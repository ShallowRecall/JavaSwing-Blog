package com.zyproject.jdbc;

import com.zyproject.TestDatabase;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;

/**
 * Changes the time the database gave a row, so that a test can spread its rows over days instead of waiting for
 * the clock. The database keeps whole seconds and gives a time back as it was given.
 */
public final class StoredTimes {
    private StoredTimes() {
    }

    public static void articleCreatedAt(long articleId, Instant time) {
        store("update articles set created_at=? where id=?", time, articleId);
    }

    public static void articleUpdatedAt(long articleId, Instant time) {
        store("update articles set updated_at=? where id=?", time, articleId);
    }

    /** The event an article got last is the one its latest review wrote. */
    public static void lastEventCreatedAt(long articleId, Instant time) {
        // MySQL refuses a subquery on the table being updated unless a derived table stands between the two.
        store("update article_review_events set created_at=? where id=(select id from (select max(id) as id "
                + "from article_review_events where article_id=?) as last)", time, articleId);
    }

    private static void store(String sql, Instant time, long id) {
        try (Connection connection = TestDatabase.dataSource().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setTimestamp(1, Timestamp.from(time));
            statement.setLong(2, id);
            int changed = statement.executeUpdate();
            if (changed != 1) {
                throw new IllegalStateException("Storing a time changed " + changed + " rows instead of one");
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Could not store a time", e);
        }
    }
}
