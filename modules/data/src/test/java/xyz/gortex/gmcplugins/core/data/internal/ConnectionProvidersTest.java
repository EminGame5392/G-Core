// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.data.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.Driver;
import java.sql.DriverPropertyInfo;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.SQLFeatureNotSupportedException;
import java.sql.Statement;
import java.time.Duration;
import java.util.Properties;
import java.util.logging.Logger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import xyz.gortex.gmcplugins.core.data.SqlDialect;

class ConnectionProvidersTest {
    @TempDir
    Path directory;

    @Test
    void sqliteKeepsOneConfiguredConnectionAndExplicitTransactions() throws Exception {
        Path file = directory.resolve("nested/db.sqlite");
        SqliteConnectionProvider provider = new SqliteConnectionProvider(new org.sqlite.JDBC(),
                new JdbcTarget("jdbc:sqlite:" + file, new Properties()), Duration.ofSeconds(2));
        Connection first = provider.acquire();
        assertEquals(1, provider.active());
        assertEquals("wal", pragma(first, "journal_mode"));
        assertEquals("1", pragma(first, "foreign_keys"));
        assertEquals("2000", pragma(first, "busy_timeout"));

        provider.begin(first, false);
        execute(first, "CREATE TABLE t (v INTEGER)");
        execute(first, "INSERT INTO t VALUES (1)");
        provider.commit(first);
        provider.release(first, false);
        assertEquals(0, provider.active());
        assertTrue(Files.exists(file));

        Connection second = provider.acquire();
        assertSame(first, second);
        provider.begin(second, true);
        SQLException readOnly = assertThrows(SQLException.class,
                () -> execute(second, "INSERT INTO t VALUES (2)"));
        assertTrue(String.valueOf(readOnly.getMessage()).toLowerCase().contains("readonly")
                || String.valueOf(readOnly.getMessage()).toLowerCase().contains("read-only")
                || String.valueOf(readOnly.getMessage()).contains("SQLITE_READONLY"));
        provider.rollback(second);
        assertEquals("0", pragma(second, "query_only"));
        provider.release(second, true);

        Connection third = provider.acquire();
        assertNotSame(first, third);
        assertTrue(first.isClosed());
        provider.abort(third);
        provider.close();
        assertFalse(third.isClosed(), "in-use connection closes on release");
        provider.release(third, false);
        assertTrue(third.isClosed());
        assertThrows(SQLException.class, provider::acquire);
    }

    @Test
    void sqliteReportsUnusableTargets() throws Exception {
        Path blocker = Files.createFile(directory.resolve("blocker"));
        SqliteConnectionProvider nested = new SqliteConnectionProvider(new org.sqlite.JDBC(),
                new JdbcTarget("jdbc:sqlite:" + blocker.resolve("db.sqlite"), new Properties()),
                Duration.ofSeconds(1));
        assertEquals("08001", assertThrows(SQLException.class, nested::acquire).getSQLState());

        SqliteConnectionProvider rejected = new SqliteConnectionProvider(new NullDriver(),
                new JdbcTarget("jdbc:sqlite:" + directory.resolve("x.db"), new Properties()),
                Duration.ofSeconds(1));
        assertEquals("08001", assertThrows(SQLException.class, rejected::acquire).getSQLState());
        rejected.close();
    }

    @Test
    void pooledProviderUsesDriverInstanceAndEvictsBrokenConnections() throws Exception {
        Path file = directory.resolve("pool.db");
        ProfileSettings settings = ProfileSettings.builder(SqlDialect.POSTGRESQL)
                .poolMaxSize(2).connectionTimeout(Duration.ofSeconds(2)).build();
        PooledConnectionProvider provider = new PooledConnectionProvider("test", settings,
                new org.sqlite.JDBC(), new JdbcTarget("jdbc:sqlite:" + file, new Properties()));
        assertEquals(0, provider.active());
        Connection connection = provider.acquire();
        assertEquals(1, provider.active());
        assertFalse(connection.getAutoCommit());
        connection.setAutoCommit(true);
        provider.begin(connection, false);
        assertFalse(connection.getAutoCommit());
        execute(connection, "CREATE TABLE p (v INTEGER)");
        provider.commit(connection);
        execute(connection, "INSERT INTO p VALUES (1)");
        provider.rollback(connection);
        provider.release(connection, false);

        Connection broken = provider.acquire();
        provider.release(broken, true);
        Connection aborted = provider.acquire();
        provider.abort(aborted);
        provider.release(aborted, true);
        provider.close();
        provider.close();
        assertEquals(0, provider.active());
        assertEquals("08003", assertThrows(SQLException.class, provider::acquire).getSQLState());
    }

    @Test
    void driverDataSourceRejectsForeignCredentialsAndNullConnections() throws Exception {
        PooledConnectionProvider.DriverDataSource source = new PooledConnectionProvider.DriverDataSource(
                new NullDriver(), new JdbcTarget("jdbc:none:", new Properties()));
        assertEquals("08001", assertThrows(SQLException.class, source::getConnection).getSQLState());
        assertThrows(SQLFeatureNotSupportedException.class, () -> source.getConnection("u", "p"));
        assertThrows(SQLFeatureNotSupportedException.class, source::getParentLogger);
        assertThrows(SQLException.class, () -> source.unwrap(String.class));
        assertFalse(source.isWrapperFor(String.class));
        source.setLoginTimeout(7);
        assertEquals(7, source.getLoginTimeout());
        source.setLogWriter(null);
        assertEquals(null, source.getLogWriter());
    }

    @Test
    void standardFactoryChoosesProviderByEngine() {
        ConnectionProviderFactory factory = ConnectionProviderFactory.standard();
        ConnectionProvider sqlite = factory.create("default", ProfileSettings.defaultSqlite(),
                new org.sqlite.JDBC(), new char[0], directory);
        ConnectionProvider pooled = factory.create("net",
                ProfileSettings.builder(SqlDialect.MYSQL).username("u").build(),
                new NullDriver(), new char[0], directory);
        assertTrue(sqlite instanceof SqliteConnectionProvider);
        assertTrue(pooled instanceof PooledConnectionProvider);
        sqlite.close();
        pooled.close();
    }

    static String pragma(Connection connection, String name) throws SQLException {
        try (Statement statement = connection.createStatement();
                ResultSet resultSet = statement.executeQuery("PRAGMA " + name)) {
            resultSet.next();
            return resultSet.getString(1).toLowerCase();
        }
    }

    static void execute(Connection connection, String sql) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }

    static final class NullDriver implements Driver {
        @Override public Connection connect(String url, Properties info) { return null; }
        @Override public boolean acceptsURL(String url) { return false; }
        @Override public DriverPropertyInfo[] getPropertyInfo(String url, Properties info) {
            return new DriverPropertyInfo[0];
        }
        @Override public int getMajorVersion() { return 0; }
        @Override public int getMinorVersion() { return 0; }
        @Override public boolean jdbcCompliant() { return false; }
        @Override public Logger getParentLogger() throws SQLFeatureNotSupportedException {
            throw new SQLFeatureNotSupportedException();
        }
    }
}
