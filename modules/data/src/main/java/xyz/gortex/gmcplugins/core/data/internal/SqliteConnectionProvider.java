// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.data.internal;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.Driver;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.Objects;

/**
 * Single SQLite connection used by one worker thread. Transactions are explicit
 * {@code BEGIN IMMEDIATE} (writes) or {@code BEGIN} with {@code query_only} (reads), so an
 * idle connection holds no file lock and other processes can use the database.
 */
final class SqliteConnectionProvider implements ConnectionProvider {
    private final Driver driver;
    private final JdbcTarget target;
    private final long busyTimeoutMillis;
    private Connection connection;
    private volatile boolean inUse;
    private boolean readOnlyTransaction;
    private boolean closed;

    SqliteConnectionProvider(Driver driver, JdbcTarget target, Duration busyTimeout) {
        this.driver = Objects.requireNonNull(driver, "driver");
        this.target = Objects.requireNonNull(target, "target");
        this.busyTimeoutMillis = Math.min(Integer.MAX_VALUE, busyTimeout.toMillis());
    }

    @Override
    public synchronized Connection acquire() throws SQLException {
        if (closed) {
            throw new SQLException("SQLite provider is closed", "08003");
        }
        if (connection == null || connection.isClosed()) {
            connection = open();
        }
        inUse = true;
        return connection;
    }

    private Connection open() throws SQLException {
        String url = target.url();
        Path file = Paths.get(url.substring("jdbc:sqlite:".length()));
        try {
            Path parent = file.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
        } catch (IOException | SecurityException failure) {
            throw new SQLException("Cannot create the SQLite directory", "08001", failure);
        }
        Connection opened = driver.connect(url, target.properties());
        if (opened == null) {
            throw new SQLException("SQLite driver rejected the URL", "08001");
        }
        try (Statement statement = opened.createStatement()) {
            statement.execute("PRAGMA busy_timeout = " + busyTimeoutMillis);
            statement.execute("PRAGMA journal_mode = WAL");
            statement.execute("PRAGMA synchronous = NORMAL");
            statement.execute("PRAGMA foreign_keys = ON");
        } catch (SQLException failure) {
            closeQuietly(opened);
            throw failure;
        }
        return opened;
    }

    @Override
    public void begin(Connection connection, boolean readOnly) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            if (readOnly) {
                statement.execute("PRAGMA query_only = 1");
                statement.execute("BEGIN");
            } else {
                statement.execute("BEGIN IMMEDIATE");
            }
        }
        readOnlyTransaction = readOnly;
    }

    @Override
    public void commit(Connection connection) throws SQLException {
        finish(connection, "COMMIT");
    }

    @Override
    public void rollback(Connection connection) throws SQLException {
        finish(connection, "ROLLBACK");
    }

    private void finish(Connection connection, String sql) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute(sql);
        } finally {
            if (readOnlyTransaction) {
                readOnlyTransaction = false;
                try (Statement statement = connection.createStatement()) {
                    statement.execute("PRAGMA query_only = 0");
                }
            }
        }
    }

    @Override
    public synchronized void release(Connection released, boolean broken) {
        inUse = false;
        readOnlyTransaction = false;
        if ((broken || closed) && released == connection) {
            closeQuietly(connection);
            connection = null;
        }
    }

    /** SQLite JDBC cannot interrupt a statement safely from another thread. */
    @Override
    public void abort(Connection connection) {
    }

    @Override
    public int active() {
        return inUse ? 1 : 0;
    }

    @Override
    public synchronized void close() {
        closed = true;
        if (!inUse && connection != null) {
            closeQuietly(connection);
            connection = null;
        }
    }

    private static void closeQuietly(Connection value) {
        try {
            value.close();
        } catch (SQLException ignored) {
            // The connection is discarded either way.
        }
    }
}
