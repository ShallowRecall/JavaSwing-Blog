package com.zyproject.jdbc;

import com.zyproject.domain.ArticleStatus;
import com.zyproject.domain.ReviewDecision;
import com.zyproject.domain.ReviewEvent;
import com.zyproject.repository.ReviewEventRepository;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

public final class JdbcReviewEventRepository implements ReviewEventRepository {
    private static final String INSERT = "insert into article_review_events(article_id, reviewer_id, decision, reason, "
            + "created_at) values (?, ?, ?, ?, current_timestamp)";
    /** Requiring the expected status makes the transition conditional, so two reviews of one article cannot both win. */
    private static final String TRANSITION = "update articles set status=?, updated_at=current_timestamp "
            + "where id=? and status=?";

    private final DataSource dataSource;

    public JdbcReviewEventRepository(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Override
    public boolean apply(ReviewEvent event, ArticleStatus expected, ArticleStatus next) {
        return JdbcSupport.inTransaction(dataSource, "apply review decision", connection -> {
            try (PreparedStatement statement = connection.prepareStatement(TRANSITION)) {
                statement.setString(1, next.name());
                statement.setLong(2, event.articleId());
                statement.setString(3, expected.name());
                if (statement.executeUpdate() != 1) {
                    return false;
                }
            }
            insert(event, connection);
            return true;
        });
    }

    private static void insert(ReviewEvent event, Connection connection) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(INSERT)) {
            statement.setLong(1, event.articleId());
            statement.setLong(2, event.reviewerId());
            statement.setString(3, event.decision().name());
            statement.setString(4, event.reason());
            statement.executeUpdate();
        }
    }

    @Override
    public Optional<ReviewEvent> findLatest(long articleId) {
        String sql = "select id, article_id, reviewer_id, decision, reason, created_at from article_review_events "
                + "where article_id=? order by id desc limit 1";
        try (var connection = JdbcSupport.connection(dataSource);
             var statement = connection.prepareStatement(sql)) {
            statement.setLong(1, articleId);
            try (var rs = statement.executeQuery()) {
                if (!rs.next()) {
                    return Optional.empty();
                }
                Timestamp created = rs.getTimestamp("created_at");
                return Optional.of(new ReviewEvent(rs.getLong("id"), rs.getLong("article_id"),
                        rs.getLong("reviewer_id"), ReviewDecision.valueOf(rs.getString("decision")),
                        rs.getString("reason"), created == null ? null : created.toInstant()));
            }
        } catch (SQLException e) {
            throw JdbcSupport.failure("find latest review event", e);
        }
    }

    @Override
    public Map<Long, Instant> firstApprovals(Collection<Long> articleIds) {
        if (articleIds.isEmpty()) {
            return Map.of();
        }
        String sql = "select article_id, min(created_at) as first_approved from article_review_events "
                + "where decision='APPROVED' and article_id in ("
                + String.join(",", Collections.nCopies(articleIds.size(), "?")) + ") group by article_id";
        Map<Long, Instant> firstApprovals = new HashMap<>();
        try (var connection = JdbcSupport.connection(dataSource);
             var statement = connection.prepareStatement(sql)) {
            int index = 1;
            for (Long articleId : articleIds) {
                statement.setObject(index++, articleId);
            }
            try (var rs = statement.executeQuery()) {
                while (rs.next()) {
                    firstApprovals.put(rs.getLong("article_id"), rs.getTimestamp("first_approved").toInstant());
                }
            }
        } catch (SQLException e) {
            throw JdbcSupport.failure("find first approvals", e);
        }
        return firstApprovals;
    }
}
