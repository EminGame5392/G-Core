// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.data.internal;

import java.time.Duration;
import java.util.Objects;
import xyz.gortex.gmcplugins.core.data.SqlDialect;

/** Immutable operator settings of one database profile. Contains no resolved secrets. */
public final class ProfileSettings {
    /** Where a PostgreSQL owner's tables live. */
    public enum SchemaMode { PUBLIC, PER_PLUGIN }

    /** Transport encryption request. */
    public enum SslMode { DISABLE, PREFER, REQUIRE }

    static final int MAX_POOL_SIZE = 64;
    static final int MAX_QUEUE_CAPACITY = 10_000;

    private final SqlDialect engine;
    private final String file;
    private final String host;
    private final int port;
    private final String database;
    private final String username;
    private final String passwordReference;
    private final SchemaMode schemaMode;
    private final int poolMaxSize;
    private final Duration connectionTimeout;
    private final Duration maxLifetime;
    private final int queueCapacity;
    private final Duration operationTimeout;
    private final Duration lockTimeout;
    private final SslMode ssl;

    private ProfileSettings(Builder builder) {
        this.engine = Objects.requireNonNull(builder.engine, "engine");
        this.file = Objects.requireNonNull(builder.file, "file");
        this.host = Objects.requireNonNull(builder.host, "host");
        this.port = builder.port;
        this.database = Objects.requireNonNull(builder.database, "database");
        this.username = Objects.requireNonNull(builder.username, "username");
        this.passwordReference = Objects.requireNonNull(builder.passwordReference, "password");
        this.schemaMode = Objects.requireNonNull(builder.schemaMode, "schemaMode");
        this.poolMaxSize = builder.poolMaxSize;
        this.connectionTimeout = Objects.requireNonNull(builder.connectionTimeout, "connectionTimeout");
        this.maxLifetime = Objects.requireNonNull(builder.maxLifetime, "maxLifetime");
        this.queueCapacity = builder.queueCapacity;
        this.operationTimeout = Objects.requireNonNull(builder.operationTimeout, "operationTimeout");
        this.lockTimeout = Objects.requireNonNull(builder.lockTimeout, "lockTimeout");
        this.ssl = Objects.requireNonNull(builder.ssl, "ssl");
        if (poolMaxSize < 1 || poolMaxSize > MAX_POOL_SIZE) {
            throw new IllegalArgumentException("pool max-size must be 1.." + MAX_POOL_SIZE);
        }
        if (queueCapacity < 1 || queueCapacity > MAX_QUEUE_CAPACITY) {
            throw new IllegalArgumentException("queue capacity must be 1.." + MAX_QUEUE_CAPACITY);
        }
        if (port < 0 || port > 65_535) {
            throw new IllegalArgumentException("port must be 0..65535");
        }
        requirePositive(connectionTimeout, "connection-timeout");
        requirePositive(maxLifetime, "max-lifetime");
        requirePositive(operationTimeout, "operation-timeout");
        requirePositive(lockTimeout, "lock-timeout");
    }

    public static Builder builder(SqlDialect engine) {
        return new Builder(engine);
    }

    /** Built-in {@code default} profile: SQLite file in the G-Core directory. */
    public static ProfileSettings defaultSqlite() {
        return builder(SqlDialect.SQLITE).build();
    }

    public SqlDialect engine() { return engine; }
    public String file() { return file; }
    public String host() { return host; }

    /** Configured port, or the engine default when the setting is {@code 0}. */
    public int port() {
        if (port != 0) return port;
        switch (engine) {
            case POSTGRESQL: return 5432;
            case MYSQL:
            case MARIADB: return 3306;
            default: return 0;
        }
    }

    public String database() { return database; }
    public String username() { return username; }
    /** Secret reference such as {@code ${SECRET:db}}, or empty for no password. */
    public String passwordReference() { return passwordReference; }
    public SchemaMode schemaMode() { return schemaMode; }
    public int poolMaxSize() { return poolMaxSize; }
    public Duration connectionTimeout() { return connectionTimeout; }
    public Duration maxLifetime() { return maxLifetime; }
    public int queueCapacity() { return queueCapacity; }
    public Duration operationTimeout() { return operationTimeout; }
    public Duration lockTimeout() { return lockTimeout; }
    public SslMode ssl() { return ssl; }

    /** Number of worker threads: one for SQLite, the pool size otherwise. */
    int workerThreads() {
        return engine == SqlDialect.SQLITE ? 1 : poolMaxSize;
    }

    /** Settings that differ only by the password are still considered different. */
    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof ProfileSettings)) return false;
        ProfileSettings that = (ProfileSettings) other;
        return engine == that.engine && file.equals(that.file) && host.equals(that.host)
                && port == that.port && database.equals(that.database)
                && username.equals(that.username)
                && passwordReference.equals(that.passwordReference)
                && schemaMode == that.schemaMode && poolMaxSize == that.poolMaxSize
                && connectionTimeout.equals(that.connectionTimeout)
                && maxLifetime.equals(that.maxLifetime) && queueCapacity == that.queueCapacity
                && operationTimeout.equals(that.operationTimeout)
                && lockTimeout.equals(that.lockTimeout) && ssl == that.ssl;
    }

    @Override
    public int hashCode() {
        return Objects.hash(engine, file, host, port, database, username, schemaMode, poolMaxSize);
    }

    /** Never prints secrets or connection targets. */
    @Override
    public String toString() {
        return "ProfileSettings{" + engine + '}';
    }

    private static void requirePositive(Duration value, String name) {
        if (value.isZero() || value.isNegative()) {
            throw new IllegalArgumentException(name + " must be positive");
        }
    }

    /** Mutable builder with documented defaults. */
    public static final class Builder {
        private SqlDialect engine;
        private String file = "data/gcore.db";
        private String host = "127.0.0.1";
        private int port;
        private String database = "gcore";
        private String username = "";
        private String passwordReference = "";
        private SchemaMode schemaMode = SchemaMode.PUBLIC;
        private int poolMaxSize = 8;
        private Duration connectionTimeout = Duration.ofSeconds(5);
        private Duration maxLifetime = Duration.ofMinutes(30);
        private int queueCapacity = 256;
        private Duration operationTimeout = Duration.ofSeconds(10);
        private Duration lockTimeout = Duration.ofSeconds(30);
        private SslMode ssl = SslMode.PREFER;

        private Builder(SqlDialect engine) {
            this.engine = Objects.requireNonNull(engine, "engine");
        }

        Builder() {
        }

        public Builder engine(SqlDialect value) { engine = value; return this; }
        public Builder file(String value) { file = value; return this; }
        public Builder host(String value) { host = value; return this; }
        public Builder port(int value) { port = value; return this; }
        public Builder database(String value) { database = value; return this; }
        public Builder username(String value) { username = value; return this; }
        public Builder password(String reference) { passwordReference = reference; return this; }
        public Builder schemaMode(SchemaMode value) { schemaMode = value; return this; }
        public Builder poolMaxSize(int value) { poolMaxSize = value; return this; }
        public Builder connectionTimeout(Duration value) { connectionTimeout = value; return this; }
        public Builder maxLifetime(Duration value) { maxLifetime = value; return this; }
        public Builder queueCapacity(int value) { queueCapacity = value; return this; }
        public Builder operationTimeout(Duration value) { operationTimeout = value; return this; }
        public Builder lockTimeout(Duration value) { lockTimeout = value; return this; }
        public Builder ssl(SslMode value) { ssl = value; return this; }

        public ProfileSettings build() {
            return new ProfileSettings(this);
        }
    }
}
