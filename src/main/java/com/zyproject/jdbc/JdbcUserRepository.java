package com.zyproject.jdbc;

import com.zyproject.domain.Role;
import com.zyproject.domain.User;
import com.zyproject.repository.UserRepository;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.EnumSet;
import java.util.Optional;

public final class JdbcUserRepository implements UserRepository {
    private static final String INSERT_USER = "insert into users(username, password_hash, enabled) values (?, ?, true)";
    private static final String INSERT_USER_WITH_ADDRESS = "insert into users(username, password_hash, enabled, "
            + "email) values (?, ?, true, ?)";
    private static final String INSERT_ROLE = "insert into user_roles(user_id, role_id) "
            + "select ?, id from roles where name=?";
    private static final String SELECT = "select u.id, u.username, u.password_hash, u.enabled, u.email, "
            + "u.email_verified_at, r.name as role_name from users u left join user_roles ur on ur.user_id=u.id "
            + "left join roles r on r.id=ur.role_id where ";

    private final DataSource dataSource;

    public JdbcUserRepository(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Override
    public Optional<User> findByUsername(String username) {
        return find("u.username = ?", username);
    }

    @Override
    public Optional<User> findById(long id) {
        return find("u.id = ?", id);
    }

    @Override
    public Optional<User> findByEmail(String email) {
        // The column's collation (utf8mb4_0900_ai_ci) matches an address whatever its case, as its unique key does.
        return find("u.email = ?", email);
    }

    @Override
    public User create(String username, String passwordHash, Role role) {
        return create(username, passwordHash, role, null);
    }

    @Override
    public User create(String username, String passwordHash, Role role, String email) {
        return JdbcSupport.inTransaction(dataSource, "create user", connection -> {
            long id;
            try (PreparedStatement userStatement = connection.prepareStatement(
                    email == null ? INSERT_USER : INSERT_USER_WITH_ADDRESS,
                    Statement.RETURN_GENERATED_KEYS)) {
                userStatement.setString(1, username);
                userStatement.setString(2, passwordHash);
                if (email != null) {
                    userStatement.setString(3, email);
                }
                userStatement.executeUpdate();
                try (ResultSet keys = userStatement.getGeneratedKeys()) {
                    if (!keys.next()) {
                        throw new IllegalStateException("Database did not return a user id");
                    }
                    id = keys.getLong(1);
                }
            }
            try (PreparedStatement roleStatement = connection.prepareStatement(INSERT_ROLE)) {
                roleStatement.setLong(1, id);
                roleStatement.setString(2, role.name());
                if (roleStatement.executeUpdate() != 1) {
                    throw new IllegalStateException("Role does not exist: " + role);
                }
            }
            return find("u.id = ?", id, connection).orElseThrow(
                    () -> new IllegalStateException("Created user was not found"));
        });
    }

    private Optional<User> find(String predicate, Object value) {
        try (Connection connection = JdbcSupport.connection(dataSource)) {
            return find(predicate, value, connection);
        } catch (SQLException e) {
            throw JdbcSupport.failure("find user", e);
        }
    }

    private static Optional<User> find(String predicate, Object value, Connection connection) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(SELECT + predicate + " order by r.id")) {
            statement.setObject(1, value);
            try (ResultSet rs = statement.executeQuery()) {
                User user = null;
                EnumSet<Role> roles = EnumSet.noneOf(Role.class);
                while (rs.next()) {
                    if (user == null) {
                        user = new User(rs.getLong("id"), rs.getString("username"),
                                rs.getString("password_hash"), roles, rs.getBoolean("enabled"), rs.getString("email"),
                                instant(rs.getTimestamp("email_verified_at")));
                    }
                    String role = rs.getString("role_name");
                    if (role != null) {
                        try {
                            roles.add(Role.valueOf(role));
                        } catch (IllegalArgumentException ignored) {
                            // Unknown roles stay in the database but grant no application privileges.
                        }
                    }
                }
                if (user == null) {
                    return Optional.empty();
                }
                return Optional.of(new User(user.id(), user.username(), user.passwordHash(), roles, user.enabled(),
                        user.email(), user.emailVerifiedAt()));
            }
        }
    }

    private static Instant instant(Timestamp timestamp) {
        return timestamp == null ? null : timestamp.toInstant();
    }
}
