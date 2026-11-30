// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.data.internal;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import com.zaxxer.hikari.HikariPoolMXBean;
import java.io.PrintWriter;
import java.sql.Connection;
import java.sql.Driver;
import java.sql.SQLException;
import java.sql.SQLFeatureNotSupportedException;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Logger;
import javax.sql.DataSource;

/** HikariCP pool of a network profile, created lazily on the first worker request. */
final class PooledConnectionProvider implements ConnectionProvider {
    private final String profile;
    private final ProfileSettings settings;
    private final Driver driver;
    private final JdbcTarget target;
    private HikariDataSource dataSource;
    private boolean closed;

    PooledConnectionProvider(
            String profile, ProfileSettings settings, Driver driver, JdbcTarget target) {
        this.profile = Objects.requireNonNull(profile, "profile");
        this.settings = Objects.requireNonNull(settings, "settings");
        this.driver = Objects.requireNonNull(driver, "driver");
        this.target = Objects.requireNonNull(target, "target");
    }

    @Override
    public Connection acquire() throws SQLException {
        return pool().getConnection();
    }

    private synchronized HikariDataSource pool() throws SQLException {
        if (closed) {
            throw new SQLException("Connection pool is closed", "08003");
        }
        if (dataSource == null) {
            HikariConfig config = new HikariConfig();
            config.setPoolName("gcore-db-" + profile);
            config.setDataSource(new DriverDataSource(driver, target));
            config.setMaximumPoolSize(settings.poolMaxSize());
            config.setMinimumIdle(Math.min(2, settings.poolMaxSize()));
            config.setConnectionTimeout(Math.max(250L, settings.connectionTimeout().toMillis()));
            config.setValidationTimeout(
                    Math.max(250L, Math.min(5_000L, settings.connectionTimeout().toMillis())));
            config.setMaxLifetime(Math.max(30_000L, settings.maxLifetime().toMillis()));
            config.setIdleTimeout(Math.min(600_000L,
                    Math.max(10_000L, settings.maxLifetime().toMillis() / 2)));
            config.setAutoCommit(false);
            config.setInitializationFailTimeout(-1L);
            config.setThreadFactory(DaemonThreads.factory("gcore-db-" + profile + "-pool"));
            dataSource = new HikariDataSource(config);
        }
        return dataSource;
    }

    @Override
    public void begin(Connection connection, boolean readOnly) throws SQLException {
        if (connection.getAutoCommit()) {
            connection.setAutoCommit(false);
        }
        connection.setReadOnly(readOnly);
    }

    @Override
    public void commit(Connection connection) throws SQLException {
        connection.commit();
    }

    @Override
    public void rollback(Connection connection) throws SQLException {
        connection.rollback();
    }

    @Override
    public void release(Connection connection, boolean broken) {
        HikariDataSource current;
        synchronized (this) {
            current = dataSource;
        }
        if (broken && current != null) {
            current.evictConnection(connection);
            return;
        }
        try {
            connection.close();
        } catch (SQLException ignored) {
            // Hikari already discards connections that fail to close.
        }
    }

    @Override
    public void abort(Connection connection) {
        try {
            connection.abort(Runnable::run);
        } catch (SQLException | RuntimeException ignored) {
            // Best effort: the operation is already completed with a timeout.
        }
    }

    @Override
    public int active() {
        HikariDataSource current;
        synchronized (this) {
            current = dataSource;
        }
        if (current == null) {
            return 0;
        }
        HikariPoolMXBean bean = current.getHikariPoolMXBean();
        return bean == null ? 0 : Math.max(0, bean.getActiveConnections());
    }

    @Override
    public void close() {
        HikariDataSource current;
        synchronized (this) {
            closed = true;
            current = dataSource;
            dataSource = null;
        }
        if (current != null) {
            current.close();
        }
    }

    /** Connects through a driver instance, bypassing {@code DriverManager}. */
    static final class DriverDataSource implements DataSource {
        private final Driver driver;
        private final JdbcTarget target;
        private final AtomicInteger loginTimeout = new AtomicInteger();

        DriverDataSource(Driver driver, JdbcTarget target) {
            this.driver = driver;
            this.target = target;
        }

        @Override
        public Connection getConnection() throws SQLException {
            Connection connection = driver.connect(target.url(), target.properties());
            if (connection == null) {
                throw new SQLException("Driver rejected the JDBC URL", "08001");
            }
            return connection;
        }

        @Override
        public Connection getConnection(String username, String password) throws SQLException {
            throw new SQLFeatureNotSupportedException("Credentials come from the profile");
        }

        @Override public PrintWriter getLogWriter() { return null; }
        @Override public void setLogWriter(PrintWriter out) { }
        @Override public void setLoginTimeout(int seconds) { loginTimeout.set(seconds); }
        @Override public int getLoginTimeout() { return loginTimeout.get(); }

        @Override
        public Logger getParentLogger() throws SQLFeatureNotSupportedException {
            throw new SQLFeatureNotSupportedException();
        }

        @Override
        public <T> T unwrap(Class<T> type) throws SQLException {
            throw new SQLException("Not a wrapper");
        }

        @Override
        public boolean isWrapperFor(Class<?> type) {
            return false;
        }
    }
}
