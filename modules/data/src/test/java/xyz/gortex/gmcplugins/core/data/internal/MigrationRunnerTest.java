// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.data.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import xyz.gortex.gmcplugins.core.data.DatabaseDefinition;
import xyz.gortex.gmcplugins.core.data.DatabaseException;
import xyz.gortex.gmcplugins.core.data.MigrationScript;
import xyz.gortex.gmcplugins.core.data.SqlDialect;
import xyz.gortex.gmcplugins.core.result.GCoreProblem;

class MigrationRunnerTest {
    private static final String V1 = "CREATE TABLE demo_items (id INTEGER PRIMARY KEY, name TEXT);";
    private static final String V2 = "INSERT INTO demo_items (id, name) VALUES (1, 'a;b');\r\n"
            + "INSERT INTO demo_items (id, name) VALUES (2, 'c');";

    @TempDir
    Path directory;

    private final List<GCoreProblem> problems = new ArrayList<GCoreProblem>();
    private final AtomicLong nanos = new AtomicLong();

    @Test
    void sqliteAppliesOnceAndVerifiesChecksums() throws Exception {
        SqliteConnectionProvider provider = sqlite("m.db");
        MigrationRunner runner = runner(ProfileSettings.defaultSqlite(), provider);
        Connection connection = provider.acquire();

        assertEquals(1, runner.migrate(connection, definition(V1)));
        assertEquals(1, runner.migrate(connection, definition(V1, V2)));
        assertEquals(0, runner.migrate(connection, definition(V1, V2)));
        assertEquals(2, count(connection, "SELECT COUNT(*) FROM demo_items"));
        assertEquals(2, count(connection, "SELECT COUNT(*) FROM gcore_schema_history"
                + " WHERE owner_id = 'demo' AND success = 1"));
        assertEquals("gcore_schema_history", runner.historyTable());

        DatabaseException changed = assertThrows(DatabaseException.class,
                () -> runner.migrate(connection, definition(V1, V2 + " -- edited")));
        assertEquals(DatabaseException.MIGRATION_CHECKSUM, changed.code());
        assertEquals("2", changed.problem().context().get("version"));
        DatabaseException future = assertThrows(DatabaseException.class,
                () -> runner.migrate(connection, definition(V1)));
        assertEquals(DatabaseException.MIGRATION_FUTURE, future.code());
        assertEquals(2, count(connection, "SELECT COUNT(*) FROM demo_items"), "data intact");
        provider.release(connection, false);
        provider.close();
    }

    @Test
    void sqliteFailedMigrationRollsBackEverything() throws Exception {
        SqliteConnectionProvider provider = sqlite("f.db");
        MigrationRunner runner = runner(ProfileSettings.defaultSqlite(), provider);
        Connection connection = provider.acquire();
        DatabaseException failed = assertThrows(DatabaseException.class, () -> runner.migrate(
                connection, definition(V1, "INSERT INTO missing_table VALUES (1);")));
        assertEquals(DatabaseException.MIGRATION_FAILED, failed.code());
        assertEquals("false", failed.problem().context().get("dirty"));
        assertTrue(problems.isEmpty());
        assertFalse(tableExists(connection, "demo_items"));
        assertEquals(1, runner.migrate(connection, definition(V1)));
        provider.release(connection, false);
        provider.close();
    }

    @Test
    void sqliteDirtyGapAndUnsupportedDialectAreRejected() throws Exception {
        SqliteConnectionProvider provider = sqlite("d.db");
        MigrationRunner runner = runner(ProfileSettings.defaultSqlite(), provider);
        Connection connection = provider.acquire();
        runner.migrate(connection, definition(V1));
        execute(connection, "UPDATE gcore_schema_history SET success = 0");
        assertEquals(DatabaseException.MIGRATION_DIRTY, assertThrows(DatabaseException.class,
                () -> runner.migrate(connection, definition(V1))).code());
        execute(connection, "UPDATE gcore_schema_history SET success = 1, version = 2");
        DatabaseException gap = assertThrows(DatabaseException.class,
                () -> runner.migrate(connection, definition(V1, V2)));
        assertEquals("gap", gap.problem().context().get("reason"));

        DatabaseDefinition postgresOnly = DatabaseDefinition.builder("other")
                .migration(1, "pg", MigrationScript.perDialect(
                        Collections.singletonMap(SqlDialect.POSTGRESQL, "SELECT 1")))
                .build();
        DatabaseException unsupported = assertThrows(DatabaseException.class,
                () -> runner.migrate(connection, postgresOnly));
        assertEquals("dialect-unsupported", unsupported.problem().context().get("reason"));
        provider.release(connection, false);
        provider.close();
    }

    @Test
    void sqliteLockTimeoutWhenAnotherConnectionWrites() throws Exception {
        SqliteConnectionProvider first = sqlite("l.db");
        ProfileSettings fast = ProfileSettings.builder(SqlDialect.SQLITE)
                .lockTimeout(Duration.ofMillis(200)).build();
        SqliteConnectionProvider second = new SqliteConnectionProvider(new org.sqlite.JDBC(),
                new JdbcTarget("jdbc:sqlite:" + directory.resolve("l.db"), new Properties()),
                Duration.ofMillis(200));
        Connection holder = first.acquire();
        first.begin(holder, false);
        execute(holder, "CREATE TABLE hold (v INTEGER)");
        Connection waiter = second.acquire();
        DatabaseException timeout = assertThrows(DatabaseException.class,
                () -> runner(fast, second).migrate(waiter, definition(V1)));
        assertEquals(DatabaseException.LOCK_TIMEOUT, timeout.code());
        first.rollback(holder);
        first.release(holder, false);
        second.release(waiter, false);
        first.close();
        second.close();
    }

    @Test
    void postgresqlUsesAdvisoryLockSchemaAndPerMigrationTransactions() throws Exception {
        List<Boolean> lockAnswers = new ArrayList<Boolean>(java.util.Arrays.asList(false, true));
        FakeJdbc jdbc = new FakeJdbc((sql, parameters) -> {
            if (sql.startsWith("SELECT pg_try_advisory_lock")) {
                assertEquals(MigrationRunner.advisoryKey("demo"), parameters.get(0));
                return FakeJdbc.rows(new Object[] {lockAnswers.remove(0)});
            }
            if (sql.startsWith("SELECT version")) {
                return FakeJdbc.rows(new Object[] {1, SqlScripts.checksum(V1) + " ", 1});
            }
            return FakeJdbc.none();
        });
        ProfileSettings settings = ProfileSettings.builder(SqlDialect.POSTGRESQL).username("u")
                .schemaMode(ProfileSettings.SchemaMode.PER_PLUGIN).build();
        MigrationRunner runner = runner(settings, new FakeJdbc.Provider(jdbc.connection()));
        assertEquals("gcore.gcore_schema_history", runner.historyTable());

        assertEquals(1, runner.migrate(jdbc.connection(), definition(V1, V2)));
        List<String> log = jdbc.log;
        assertTrue(log.contains("CREATE SCHEMA IF NOT EXISTS gcore_demo"));
        assertTrue(log.contains("SET search_path TO gcore_demo"));
        int insert = log.indexOf("INSERT INTO demo_items (id, name) VALUES (1, 'a;b')");
        assertTrue(insert > 0);
        assertTrue(log.get(insert + 2).startsWith("INSERT INTO gcore.gcore_schema_history"));
        assertEquals("COMMIT", log.get(insert + 3));
        assertTrue(log.contains("RESET search_path"));
        assertEquals("SELECT pg_advisory_unlock(?)", log.get(log.size() - 2));

        ProfileSettings publicSchema = ProfileSettings.builder(SqlDialect.POSTGRESQL).username("u").build();
        assertEquals("public.gcore_schema_history",
                runner(publicSchema, new FakeJdbc.Provider(jdbc.connection())).historyTable());
    }

    @Test
    void postgresqlLockTimesOutAfterPolling() {
        FakeJdbc jdbc = new FakeJdbc((sql, parameters) -> {
            nanos.addAndGet(Duration.ofMillis(150).toNanos());
            return sql.startsWith("SELECT pg_try") ? FakeJdbc.rows(new Object[] {false}) : FakeJdbc.none();
        });
        ProfileSettings settings = ProfileSettings.builder(SqlDialect.POSTGRESQL).username("u")
                .lockTimeout(Duration.ofMillis(200)).build();
        DatabaseException timeout = assertThrows(DatabaseException.class,
                () -> runner(settings, new FakeJdbc.Provider(jdbc.connection()))
                        .migrate(jdbc.connection(), definition(V1)));
        assertEquals(DatabaseException.LOCK_TIMEOUT, timeout.code());
    }

    @Test
    void mysqlMarksMigrationDirtyBeforeNonTransactionalScript() throws Exception {
        AtomicBoolean failSecond = new AtomicBoolean(true);
        FakeJdbc jdbc = new FakeJdbc((sql, parameters) -> {
            if (sql.startsWith("SELECT GET_LOCK")) {
                assertEquals("gcore:demo", parameters.get(0));
                assertEquals(30L, parameters.get(1));
                return FakeJdbc.rows(new Object[] {1L});
            }
            if (sql.startsWith("INSERT INTO demo_items (id, name) VALUES (2") && failSecond.get()) {
                throw new SQLException("duplicate", "23000", 1062);
            }
            return FakeJdbc.none();
        });
        ProfileSettings settings = ProfileSettings.builder(SqlDialect.MYSQL).username("u").build();
        MigrationRunner runner = runner(settings, new FakeJdbc.Provider(jdbc.connection()));

        DatabaseException failed = assertThrows(DatabaseException.class,
                () -> runner.migrate(jdbc.connection(), definition(V2)));
        assertEquals(DatabaseException.MIGRATION_FAILED, failed.code());
        assertEquals("true", failed.problem().context().get("dirty"));
        assertEquals("23000", failed.problem().context().get("sqlState"));
        assertEquals(1, problems.size());
        assertEquals(DatabaseException.MIGRATION_DIRTY, problems.get(0).code());
        int marker = indexStartingWith(jdbc.log, "INSERT INTO gcore_schema_history");
        assertEquals("COMMIT", jdbc.log.get(marker + 1));
        assertTrue(jdbc.log.contains("SELECT RELEASE_LOCK(?)"));

        failSecond.set(false);
        jdbc.log.clear();
        assertEquals(1, runner.migrate(jdbc.connection(), definition(V2)));
        assertTrue(indexStartingWith(jdbc.log, "UPDATE gcore_schema_history SET success = 1") > 0);
    }

    @Test
    void mysqlLockTimeoutAndConnectionFailuresPropagate() {
        FakeJdbc busy = new FakeJdbc((sql, parameters) -> sql.startsWith("SELECT GET_LOCK")
                ? FakeJdbc.rows(new Object[] {0L}) : FakeJdbc.none());
        ProfileSettings settings = ProfileSettings.builder(SqlDialect.MARIADB).username("u").build();
        assertEquals(DatabaseException.LOCK_TIMEOUT, assertThrows(DatabaseException.class,
                () -> runner(settings, new FakeJdbc.Provider(busy.connection()))
                        .migrate(busy.connection(), definition(V1))).code());
        FakeJdbc nullLock = new FakeJdbc((sql, parameters) -> sql.startsWith("SELECT GET_LOCK")
                ? FakeJdbc.rows(new Object[] {null}) : FakeJdbc.none());
        assertEquals(DatabaseException.LOCK_TIMEOUT, assertThrows(DatabaseException.class,
                () -> runner(settings, new FakeJdbc.Provider(nullLock.connection()))
                        .migrate(nullLock.connection(), definition(V1))).code());

        FakeJdbc lost = new FakeJdbc((sql, parameters) -> {
            if (sql.startsWith("SELECT GET_LOCK")) {
                return FakeJdbc.rows(new Object[] {1L});
            }
            if (sql.startsWith("CREATE TABLE demo") || sql.startsWith("SELECT RELEASE_LOCK")) {
                throw new SQLException("connection reset", "08S01");
            }
            return FakeJdbc.none();
        });
        SQLException failure = assertThrows(SQLException.class,
                () -> runner(settings, new FakeJdbc.Provider(lost.connection()))
                        .migrate(lost.connection(), definition(V1)));
        assertEquals("08S01", failure.getSQLState());
    }

    @Test
    void advisoryKeyIsStable() {
        assertEquals(MigrationRunner.advisoryKey("demo"), MigrationRunner.advisoryKey("demo"));
        assertFalse(MigrationRunner.advisoryKey("demo") == MigrationRunner.advisoryKey("demo2"));
        assertEquals("gcore_demo", MigrationRunner.ownerSchema("demo"));
    }

    private MigrationRunner runner(ProfileSettings settings, ConnectionProvider provider) {
        return new MigrationRunner(settings, provider, problems::add, () -> 1_700_000_000_000L,
                nanos::get);
    }

    private SqliteConnectionProvider sqlite(String name) {
        return new SqliteConnectionProvider(new org.sqlite.JDBC(),
                new JdbcTarget("jdbc:sqlite:" + directory.resolve(name), new Properties()),
                Duration.ofSeconds(2));
    }

    static DatabaseDefinition definition(String... scripts) {
        DatabaseDefinition.Builder builder = DatabaseDefinition.builder("demo");
        for (int index = 0; index < scripts.length; index++) {
            builder.migration(index + 1, "step " + (index + 1), MigrationScript.common(scripts[index]));
        }
        return builder.build();
    }

    private static int indexStartingWith(List<String> log, String prefix) {
        for (int index = 0; index < log.size(); index++) {
            if (log.get(index).startsWith(prefix)) {
                return index;
            }
        }
        return -1;
    }

    static int count(Connection connection, String sql) throws SQLException {
        try (Statement statement = connection.createStatement();
                ResultSet resultSet = statement.executeQuery(sql)) {
            resultSet.next();
            return resultSet.getInt(1);
        }
    }

    private static boolean tableExists(Connection connection, String name) throws SQLException {
        return count(connection, "SELECT COUNT(*) FROM sqlite_master WHERE name = '" + name + "'") > 0;
    }

    private static void execute(Connection connection, String sql) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }
}
