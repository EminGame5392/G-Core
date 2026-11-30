// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.data.internal;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.regex.Pattern;
import xyz.gortex.gmcplugins.core.data.DatabaseDefinition;
import xyz.gortex.gmcplugins.core.data.DatabaseException;
import xyz.gortex.gmcplugins.core.data.DatabaseHealth;
import xyz.gortex.gmcplugins.core.data.DatabaseOptions;
import xyz.gortex.gmcplugins.core.data.DatabaseRegistration;
import xyz.gortex.gmcplugins.core.data.DatabaseSession;
import xyz.gortex.gmcplugins.core.data.DatabaseWork;
import xyz.gortex.gmcplugins.core.data.SqlDialect;

/** Owner's storage handle: transactions run on the profile runtime. */
final class DefaultDatabaseRegistration implements DatabaseRegistration {
    private static final Pattern TABLE = Pattern.compile(DatabaseDefinition.TABLE_PATTERN);

    private final DefaultDatabaseService service;
    private final ProfileRuntime runtime;
    private final String ownerId;
    private volatile boolean closed;

    DefaultDatabaseRegistration(
            DefaultDatabaseService service, ProfileRuntime runtime, String ownerId) {
        this.service = Objects.requireNonNull(service, "service");
        this.runtime = Objects.requireNonNull(runtime, "runtime");
        this.ownerId = Objects.requireNonNull(ownerId, "ownerId");
    }

    @Override
    public String ownerId() {
        return ownerId;
    }

    @Override
    public String profile() {
        return runtime.name();
    }

    @Override
    public SqlDialect dialect() {
        return runtime.settings().engine();
    }

    @Override
    public String table(String logicalName) {
        return tableName(ownerId, logicalName);
    }

    static String tableName(String ownerId, String logicalName) {
        Objects.requireNonNull(logicalName, "logicalName");
        if (!TABLE.matcher(logicalName).matches()) {
            throw new IllegalArgumentException(
                    "table name must match " + DatabaseDefinition.TABLE_PATTERN);
        }
        return ownerId + '_' + logicalName;
    }

    @Override
    public <T> CompletionStage<T> transaction(DatabaseWork<T> work) {
        return transaction(work, DatabaseOptions.defaults());
    }

    @Override
    public <T> CompletionStage<T> transaction(DatabaseWork<T> work, DatabaseOptions options) {
        Objects.requireNonNull(work, "work");
        Objects.requireNonNull(options, "options");
        if (closed) {
            CompletableFuture<T> failed = new CompletableFuture<T>();
            failed.completeExceptionally(DatabaseErrors.of(DatabaseException.CLOSED));
            return failed;
        }
        Duration timeout = options.timeout().orElse(runtime.settings().operationTimeout());
        boolean readOnly = options.readOnly();
        return runtime.submit((connection, operation) -> {
            ConnectionProvider provider = runtime.provider();
            provider.begin(connection, readOnly);
            boolean committed = false;
            try {
                if (runtime.settings().engine() == SqlDialect.POSTGRESQL
                        && runtime.settings().schemaMode()
                                == ProfileSettings.SchemaMode.PER_PLUGIN) {
                    try (Statement statement = connection.createStatement()) {
                        statement.execute("SET LOCAL search_path TO "
                                + MigrationRunner.ownerSchema(ownerId));
                    }
                }
                ManagedConnection managed = ManagedConnection.wrap(connection);
                T value;
                try {
                    value = work.run(new Session(managed.connection()));
                } finally {
                    managed.invalidate();
                }
                if (!operation.tryFinish()) {
                    throw new SQLException("The operation was cancelled or timed out");
                }
                provider.commit(connection);
                committed = true;
                return value;
            } finally {
                if (!committed) {
                    rollbackQuietly(provider, connection);
                }
            }
        }, timeout);
    }

    private static void rollbackQuietly(ConnectionProvider provider, Connection connection) {
        try {
            provider.rollback(connection);
        } catch (SQLException ignored) {
            // The work failure is reported instead.
        }
    }

    @Override
    public DatabaseHealth health() {
        return runtime.health();
    }

    @Override
    public void close() {
        if (!closed) {
            closed = true;
            service.release(ownerId, this);
        }
    }

    private final class Session implements DatabaseSession {
        private final Connection connection;

        private Session(Connection connection) {
            this.connection = connection;
        }

        @Override
        public Connection connection() {
            return connection;
        }

        @Override
        public SqlDialect dialect() {
            return DefaultDatabaseRegistration.this.dialect();
        }

        @Override
        public String table(String logicalName) {
            return DefaultDatabaseRegistration.this.table(logicalName);
        }
    }
}
