package com.zyproject.jdbc;

import com.zyproject.repository.DataAccessException;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;

final class JdbcSupport {
    private JdbcSupport() {
    }

    @FunctionalInterface
    interface SqlWork<T> {
        T run(Connection connection) throws SQLException;
    }

    static Connection connection(DataSource dataSource) {
        try {
            return dataSource.getConnection();
        } catch (SQLException e) {
            throw new DataAccessException("Unable to obtain a database connection", e);
        }
    }

    /** Runs multi-statement writes on one connection so they commit or roll back together. */
    static <T> T inTransaction(DataSource dataSource, String operation, SqlWork<T> work) {
        try (Connection connection = connection(dataSource)) {
            connection.setAutoCommit(false);
            try {
                T result = work.run(connection);
                connection.commit();
                return result;
            } catch (SQLException | RuntimeException | Error failure) {
                rollback(connection, failure);
                if (failure instanceof SQLException sqlException) {
                    throw failure(operation, sqlException);
                }
                throw failure;
            } finally {
                try {
                    connection.setAutoCommit(true);
                } catch (SQLException ignored) {
                    // The connection is closed right after this; the pool resets its state.
                }
            }
        } catch (SQLException e) {
            throw failure(operation, e);
        }
    }

    static DataAccessException failure(String operation, SQLException e) {
        return new DataAccessException("Database operation failed: " + operation, e);
    }

    private static void rollback(Connection connection, Throwable failure) {
        try {
            connection.rollback();
        } catch (SQLException rollbackFailure) {
            failure.addSuppressed(rollbackFailure);
        }
    }
}
