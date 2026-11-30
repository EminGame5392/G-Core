// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.data.internal;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import xyz.gortex.gmcplugins.core.data.DatabaseDefinition;
import xyz.gortex.gmcplugins.core.data.DatabaseException;
import xyz.gortex.gmcplugins.core.data.Migration;
import xyz.gortex.gmcplugins.core.data.SqlDialect;
import xyz.gortex.gmcplugins.core.result.GCoreProblem;

/**
 * Applies forward-only migrations of one owner under an engine-specific lock. Verification
 * order: dirty records, versions newer than the plugin, contiguity and checksums.
 */
final class MigrationRunner {
    static final String HISTORY = "gcore_schema_history";
    private static final long LOCK_POLL_MILLIS = 100L;
    private static final int SQLITE_BUSY = 5;

    private final ProfileSettings settings;
    private final ConnectionProvider provider;
    private final Consumer<GCoreProblem> diagnostics;
    private final LongSupplier wallClockMillis;
    private final LongSupplier nanoClock;

    MigrationRunner(
            ProfileSettings settings,
            ConnectionProvider provider,
            Consumer<GCoreProblem> diagnostics,
            LongSupplier wallClockMillis,
            LongSupplier nanoClock) {
        this.settings = Objects.requireNonNull(settings, "settings");
        this.provider = Objects.requireNonNull(provider, "provider");
        this.diagnostics = Objects.requireNonNull(diagnostics, "diagnostics");
        this.wallClockMillis = Objects.requireNonNull(wallClockMillis, "wallClockMillis");
        this.nanoClock = Objects.requireNonNull(nanoClock, "nanoClock");
    }

    /** Physical history table name, schema-qualified on PostgreSQL. */
    String historyTable() {
        if (settings.engine() != SqlDialect.POSTGRESQL) {
            return HISTORY;
        }
        return (settings.schemaMode() == ProfileSettings.SchemaMode.PER_PLUGIN
                ? "gcore." : "public.") + HISTORY;
    }

    static String ownerSchema(String ownerId) {
        return "gcore_" + ownerId;
    }

    /**
     * Verifies and applies migrations.
     *
     * @param connection connection with auto-commit disabled (SQLite: provider-managed)
     * @param definition owner's definition
     * @return number of applied migrations
     * @throws SQLException on connection failures
     */
    int migrate(Connection connection, DatabaseDefinition definition) throws SQLException {
        SqlDialect dialect = settings.engine();
        String owner = definition.ownerId();
        List<String> scripts = new ArrayList<String>();
        for (Migration migration : definition.migrations()) {
            Optional<String> sql = migration.script().sqlFor(dialect);
            if (!sql.isPresent()) {
                throw DatabaseErrors.of(DatabaseException.MIGRATION_FAILED, DatabaseErrors.context(
                        "owner", owner, "version", String.valueOf(migration.version()),
                        "reason", "dialect-unsupported", "dialect", dialect.name()), null);
            }
            scripts.add(SqlScripts.normalize(sql.get()));
        }
        lock(connection, owner);
        try {
            prepare(connection, owner);
            List<HistoryRow> rows = readHistory(connection, owner);
            int applied = verify(owner, rows, scripts);
            int count = 0;
            for (int index = applied; index < scripts.size(); index++) {
                apply(connection, owner, definition.migrations().get(index), scripts.get(index));
                count++;
            }
            if (dialect == SqlDialect.SQLITE) {
                provider.commit(connection);
            }
            return count;
        } catch (SQLException | RuntimeException failure) {
            rollbackQuietly(connection);
            throw failure;
        } finally {
            unlock(connection, owner);
        }
    }

    private void lock(Connection connection, String owner) throws SQLException {
        long timeoutMillis = settings.lockTimeout().toMillis();
        switch (settings.engine()) {
            case SQLITE:
                try {
                    provider.begin(connection, false);
                } catch (SQLException failure) {
                    if (failure.getErrorCode() == SQLITE_BUSY
                            || String.valueOf(failure.getMessage()).contains("SQLITE_BUSY")) {
                        throw lockTimeout(owner, failure);
                    }
                    throw failure;
                }
                return;
            case POSTGRESQL:
                long deadline = nanoClock.getAsLong() + TimeUnit.MILLISECONDS.toNanos(timeoutMillis);
                while (true) {
                    boolean locked = queryBoolean(connection,
                            "SELECT pg_try_advisory_lock(?)", advisoryKey(owner));
                    connection.commit();
                    if (locked) {
                        return;
                    }
                    if (nanoClock.getAsLong() - deadline >= 0) {
                        throw lockTimeout(owner, null);
                    }
                    sleep(owner);
                }
            default:
                Object result;
                try (PreparedStatement statement =
                        connection.prepareStatement("SELECT GET_LOCK(?, ?)")) {
                    statement.setString(1, lockName(owner));
                    statement.setLong(2, Math.max(1L, (timeoutMillis + 999L) / 1000L));
                    try (ResultSet resultSet = statement.executeQuery()) {
                        resultSet.next();
                        result = resultSet.getObject(1);
                    }
                }
                connection.commit();
                if (result == null || ((Number) result).intValue() != 1) {
                    throw lockTimeout(owner, null);
                }
        }
    }

    private void unlock(Connection connection, String owner) throws SQLException {
        try {
            switch (settings.engine()) {
                case SQLITE:
                    return;
                case POSTGRESQL:
                    if (settings.schemaMode() == ProfileSettings.SchemaMode.PER_PLUGIN) {
                        execute(connection, "RESET search_path");
                    }
                    queryBoolean(connection, "SELECT pg_advisory_unlock(?)", advisoryKey(owner));
                    connection.commit();
                    return;
                default:
                    try (PreparedStatement statement =
                            connection.prepareStatement("SELECT RELEASE_LOCK(?)")) {
                        statement.setString(1, lockName(owner));
                        statement.executeQuery().close();
                    }
                    connection.commit();
            }
        } catch (SQLException failure) {
            // A lost session releases engine locks; only connection failures matter here.
            if (DatabaseErrors.isConnectionFailure(failure)) {
                throw failure;
            }
        }
    }

    private void prepare(Connection connection, String owner) throws SQLException {
        SqlDialect dialect = settings.engine();
        if (dialect == SqlDialect.POSTGRESQL
                && settings.schemaMode() == ProfileSettings.SchemaMode.PER_PLUGIN) {
            execute(connection, "CREATE SCHEMA IF NOT EXISTS gcore");
            execute(connection, "CREATE SCHEMA IF NOT EXISTS " + ownerSchema(owner));
        }
        execute(connection, "CREATE TABLE IF NOT EXISTS " + historyTable() + " ("
                + "owner_id VARCHAR(64) NOT NULL, "
                + "version INTEGER NOT NULL, "
                + "description VARCHAR(200) NOT NULL, "
                + "checksum CHAR(64) NOT NULL, "
                + "applied_at BIGINT NOT NULL, "
                + "duration_ms BIGINT NOT NULL, "
                + "success SMALLINT NOT NULL, "
                + "PRIMARY KEY (owner_id, version))");
        if (dialect != SqlDialect.SQLITE) {
            connection.commit();
        }
        if (dialect == SqlDialect.POSTGRESQL
                && settings.schemaMode() == ProfileSettings.SchemaMode.PER_PLUGIN) {
            execute(connection, "SET search_path TO " + ownerSchema(owner));
            connection.commit();
        }
    }

    private List<HistoryRow> readHistory(Connection connection, String owner)
            throws SQLException {
        List<HistoryRow> rows = new ArrayList<HistoryRow>();
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT version, checksum, success FROM " + historyTable()
                        + " WHERE owner_id = ? ORDER BY version")) {
            statement.setString(1, owner);
            try (ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    rows.add(new HistoryRow(resultSet.getInt(1), resultSet.getString(2).trim(),
                            resultSet.getInt(3) != 0));
                }
            }
        }
        if (settings.engine() != SqlDialect.SQLITE) {
            connection.commit();
        }
        return rows;
    }

    private int verify(String owner, List<HistoryRow> rows, List<String> scripts) {
        for (HistoryRow row : rows) {
            if (!row.success) {
                throw DatabaseErrors.of(DatabaseException.MIGRATION_DIRTY, DatabaseErrors.context(
                        "owner", owner, "version", String.valueOf(row.version)), null);
            }
        }
        for (HistoryRow row : rows) {
            if (row.version > scripts.size()) {
                throw DatabaseErrors.of(DatabaseException.MIGRATION_FUTURE, DatabaseErrors.context(
                        "owner", owner, "version", String.valueOf(row.version),
                        "known", String.valueOf(scripts.size())), null);
            }
        }
        int expected = 1;
        for (HistoryRow row : rows) {
            if (row.version != expected) {
                throw DatabaseErrors.of(DatabaseException.MIGRATION_DIRTY, DatabaseErrors.context(
                        "owner", owner, "version", String.valueOf(expected),
                        "reason", "gap"), null);
            }
            if (!row.checksum.equals(SqlScripts.checksum(scripts.get(row.version - 1)))) {
                throw DatabaseErrors.of(DatabaseException.MIGRATION_CHECKSUM,
                        DatabaseErrors.context("owner", owner,
                                "version", String.valueOf(row.version)), null);
            }
            expected++;
        }
        return rows.size();
    }

    private void apply(Connection connection, String owner, Migration migration, String sql)
            throws SQLException {
        SqlDialect dialect = settings.engine();
        boolean nonTransactional = dialect == SqlDialect.MYSQL || dialect == SqlDialect.MARIADB;
        long started = nanoClock.getAsLong();
        long appliedAt = wallClockMillis.getAsLong();
        String checksum = SqlScripts.checksum(sql);
        boolean marked = false;
        try {
            if (nonTransactional) {
                insertHistory(connection, owner, migration, checksum, appliedAt, 0L, false);
                connection.commit();
                marked = true;
            }
            for (String statement : SqlScripts.split(sql, nonTransactional)) {
                execute(connection, statement);
            }
            long duration = TimeUnit.NANOSECONDS.toMillis(nanoClock.getAsLong() - started);
            if (nonTransactional) {
                try (PreparedStatement update = connection.prepareStatement("UPDATE "
                        + historyTable() + " SET success = 1, duration_ms = ?"
                        + " WHERE owner_id = ? AND version = ?")) {
                    update.setLong(1, duration);
                    update.setString(2, owner);
                    update.setInt(3, migration.version());
                    update.executeUpdate();
                }
            } else {
                insertHistory(connection, owner, migration, checksum, appliedAt, duration, true);
            }
            if (dialect != SqlDialect.SQLITE) {
                connection.commit();
            }
        } catch (SQLException failure) {
            if (marked) {
                diagnostics.accept(GCoreProblem.of(DatabaseException.MIGRATION_DIRTY,
                        "gcore.error.database.db-migration-dirty").withContext(
                        DatabaseErrors.context("owner", owner,
                                "version", String.valueOf(migration.version()))));
            }
            if (DatabaseErrors.isConnectionFailure(failure)) {
                throw failure;
            }
            throw DatabaseErrors.of(DatabaseException.MIGRATION_FAILED, DatabaseErrors.context(
                    "owner", owner, "version", String.valueOf(migration.version()),
                    "sqlState", String.valueOf(failure.getSQLState()),
                    "dirty", String.valueOf(marked)), failure);
        }
    }

    private void insertHistory(Connection connection, String owner, Migration migration,
            String checksum, long appliedAt, long duration, boolean success) throws SQLException {
        try (PreparedStatement insert = connection.prepareStatement("INSERT INTO "
                + historyTable() + " (owner_id, version, description, checksum, applied_at,"
                + " duration_ms, success) VALUES (?, ?, ?, ?, ?, ?, ?)")) {
            insert.setString(1, owner);
            insert.setInt(2, migration.version());
            insert.setString(3, migration.description());
            insert.setString(4, checksum);
            insert.setLong(5, appliedAt);
            insert.setLong(6, duration);
            insert.setInt(7, success ? 1 : 0);
            insert.executeUpdate();
        }
    }

    private void rollbackQuietly(Connection connection) {
        try {
            if (settings.engine() == SqlDialect.SQLITE) {
                provider.rollback(connection);
            } else {
                connection.rollback();
            }
        } catch (SQLException ignored) {
            // The original failure is more useful than a rollback failure.
        }
    }

    private void sleep(String owner) {
        try {
            Thread.sleep(LOCK_POLL_MILLIS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw lockTimeout(owner, interrupted);
        }
    }

    private static DatabaseException lockTimeout(String owner, Throwable cause) {
        return DatabaseErrors.of(DatabaseException.LOCK_TIMEOUT,
                DatabaseErrors.context("owner", owner), cause);
    }

    private static boolean queryBoolean(Connection connection, String sql, long key)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, key);
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next() && resultSet.getBoolean(1);
            }
        }
    }

    private static void execute(Connection connection, String sql) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }

    static String lockName(String owner) {
        return "gcore:" + owner;
    }

    /** First 8 bytes of SHA-256 of {@code gcore:<owner>}, big-endian. */
    static long advisoryKey(String owner) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(lockName(owner).getBytes(StandardCharsets.UTF_8));
            long key = 0L;
            for (int index = 0; index < 8; index++) {
                key = (key << 8) | (digest[index] & 0xffL);
            }
            return key;
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is required by the Java platform", impossible);
        }
    }

    private static final class HistoryRow {
        private final int version;
        private final String checksum;
        private final boolean success;

        private HistoryRow(int version, String checksum, boolean success) {
            this.version = version;
            this.checksum = checksum;
            this.success = success;
        }
    }
}
