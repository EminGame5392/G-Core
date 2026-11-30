// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.testcontainers.containers.JdbcDatabaseContainer;
import org.testcontainers.mariadb.MariaDBContainer;
import org.testcontainers.mysql.MySQLContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import xyz.gortex.gmcplugins.core.config.SecretValue;
import xyz.gortex.gmcplugins.core.data.DatabaseDefinition;
import xyz.gortex.gmcplugins.core.data.DatabaseException;
import xyz.gortex.gmcplugins.core.data.DatabaseRegistration;
import xyz.gortex.gmcplugins.core.data.DatabaseStatus;
import xyz.gortex.gmcplugins.core.data.MigrationScript;
import xyz.gortex.gmcplugins.core.data.SqlDialect;
import xyz.gortex.gmcplugins.core.data.internal.DataSettings;
import xyz.gortex.gmcplugins.core.data.internal.DataSettingsSource;
import xyz.gortex.gmcplugins.core.data.internal.DefaultDatabaseService;
import xyz.gortex.gmcplugins.core.data.internal.ProfileSettings;
import xyz.gortex.gmcplugins.core.data.spi.DatabaseDriverSource;
import xyz.gortex.gmcplugins.core.result.GCoreResult;

/** Phase 4 scenarios on real network engines. Requires a running Docker engine. */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class PhaseFourContainersTest {
    private static final String CREATE = "CREATE TABLE demo_mixes ("
            + "id INTEGER PRIMARY KEY, player VARCHAR(32) NOT NULL);";
    private static final String SEED = "INSERT INTO demo_mixes (id, player) VALUES (1, 'seed');";

    private final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");
    private final MySQLContainer mysql = new MySQLContainer("mysql:8.4");
    private final MariaDBContainer mariadb = new MariaDBContainer("mariadb:11.4");
    private final List<DefaultDatabaseService> services = new ArrayList<DefaultDatabaseService>();

    @TempDir
    Path directory;

    @BeforeAll
    void startContainers() {
        Stream.of(postgres, mysql, mariadb).parallel().forEach(JdbcDatabaseContainer::start);
    }

    @AfterAll
    void stopContainers() {
        Stream.of(postgres, mysql, mariadb).forEach(JdbcDatabaseContainer::stop);
    }

    @AfterEach
    void closeServices() {
        for (DefaultDatabaseService service : services) {
            service.close();
        }
        services.clear();
    }

    Stream<Arguments> engines() {
        return Stream.of(
                Arguments.of(SqlDialect.POSTGRESQL, ProfileSettings.SchemaMode.PUBLIC),
                Arguments.of(SqlDialect.POSTGRESQL, ProfileSettings.SchemaMode.PER_PLUGIN),
                Arguments.of(SqlDialect.MYSQL, ProfileSettings.SchemaMode.PUBLIC),
                Arguments.of(SqlDialect.MARIADB, ProfileSettings.SchemaMode.PUBLIC));
    }

    @ParameterizedTest
    @MethodSource("engines")
    void concurrentOpenMigratesOnceAndChecksumChangeKeepsData(
            SqlDialect dialect, ProfileSettings.SchemaMode schema) throws Exception {
        String owner = owner(dialect, schema, "once");
        DefaultDatabaseService first = service(dialect, schema);
        DefaultDatabaseService second = service(dialect, schema);
        CompletionStage<DatabaseRegistration> left = first.open(definition(owner, CREATE, SEED));
        CompletionStage<DatabaseRegistration> right = second.open(definition(owner, CREATE, SEED));
        DatabaseRegistration a = get(left);
        get(right);
        assertEquals(dialect, a.dialect());
        assertEquals(Integer.valueOf(1), get(a.transaction(session -> count(session.connection(),
                "SELECT COUNT(*) FROM " + session.table("mixes")))));
        String history = dialect == SqlDialect.POSTGRESQL
                ? (schema == ProfileSettings.SchemaMode.PER_PLUGIN ? "gcore." : "public.")
                        + "gcore_schema_history"
                : "gcore_schema_history";
        assertEquals(Integer.valueOf(2), get(a.transaction(session -> count(session.connection(),
                "SELECT COUNT(*) FROM " + history + " WHERE owner_id = '" + owner + "'"))));

        DefaultDatabaseService restarted = service(dialect, schema);
        DatabaseException changed = failure(restarted.open(
                definition(owner, CREATE, SEED.replace("'seed'", "'edited'"))));
        assertEquals(DatabaseException.MIGRATION_CHECKSUM, changed.code());
        assertEquals(Integer.valueOf(1), get(a.transaction(session -> count(session.connection(),
                "SELECT COUNT(*) FROM " + session.table("mixes") + " WHERE player = 'seed'"))));
    }

    @ParameterizedTest
    @MethodSource("engines")
    void exceptionRollsBackTheTransaction(SqlDialect dialect, ProfileSettings.SchemaMode schema)
            throws Exception {
        String owner = owner(dialect, schema, "tx");
        DatabaseRegistration storage = get(service(dialect, schema).open(definition(owner, CREATE)));
        IllegalStateException cause = new IllegalStateException("abort");
        ExecutionException failed = assertThrows(ExecutionException.class,
                () -> storage.transaction(session -> {
                    try (PreparedStatement insert = session.connection().prepareStatement(
                            "INSERT INTO " + session.table("mixes") + " (id, player) VALUES (7, 'x')")) {
                        insert.executeUpdate();
                    }
                    throw cause;
                }).toCompletableFuture().get(30, TimeUnit.SECONDS));
        assertSame(cause, failed.getCause());
        assertEquals(Integer.valueOf(0), get(storage.transaction(session -> count(session.connection(),
                "SELECT COUNT(*) FROM " + session.table("mixes")))));
    }

    @Test
    void mysqlFailedMigrationStaysDirtyUntilManualRepair() throws Exception {
        String owner = "mysql_dirty";
        String broken = "CREATE TABLE mysql_dirty_a (id INTEGER PRIMARY KEY);"
                + "INSERT INTO missing_table VALUES (1);";
        DatabaseException failed = failure(service(SqlDialect.MYSQL, ProfileSettings.SchemaMode.PUBLIC)
                .open(definition(owner, broken)));
        assertEquals(DatabaseException.MIGRATION_FAILED, failed.code());
        assertEquals("true", failed.problem().context().get("dirty"));
        DatabaseException dirty = failure(service(SqlDialect.MYSQL, ProfileSettings.SchemaMode.PUBLIC)
                .open(definition(owner, broken)));
        assertEquals(DatabaseException.MIGRATION_DIRTY, dirty.code());
    }

    @Test
    void postgresPerPluginSchemaIsolatesOwners() throws Exception {
        DatabaseRegistration storage = get(service(SqlDialect.POSTGRESQL,
                ProfileSettings.SchemaMode.PER_PLUGIN).open(definition("pg_isolated", CREATE
                        .replace("demo_mixes", "pg_isolated_mixes"))));
        assertEquals("gcore_pg_isolated", get(storage.transaction(session -> {
            try (Statement statement = session.connection().createStatement();
                    ResultSet resultSet = statement.executeQuery(
                            "SELECT table_schema FROM information_schema.tables"
                                    + " WHERE table_name = 'pg_isolated_mixes'")) {
                resultSet.next();
                return resultSet.getString(1);
            }
        })));
    }

    @Test
    void breakerOpensWhileDatabaseIsPausedAndRecovers() throws Exception {
        ProfileSettings fast = profile(SqlDialect.POSTGRESQL, ProfileSettings.SchemaMode.PUBLIC)
                .connectionTimeout(Duration.ofSeconds(1)).operationTimeout(Duration.ofSeconds(2))
                .build();
        DefaultDatabaseService service = service(fast);
        DatabaseRegistration storage = get(service.open(definition("pg_breaker", CREATE
                .replace("demo_mixes", "pg_breaker_mixes"))));
        postgres.getDockerClient().pauseContainerCmd(postgres.getContainerId()).exec();
        try {
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(90);
            while (storage.health().status() != DatabaseStatus.DOWN) {
                assertTrue(System.nanoTime() < deadline, "breaker did not open");
                failureOrNull(storage.transaction(session -> count(session.connection(), "SELECT 1")));
            }
            assertEquals(DatabaseException.CIRCUIT_OPEN,
                    failure(storage.transaction(session -> 1)).code());
        } finally {
            postgres.getDockerClient().unpauseContainerCmd(postgres.getContainerId()).exec();
        }
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(120);
        while (true) {
            if (failureOrNull(storage.transaction(session -> count(session.connection(), "SELECT 1"))) == null) {
                break;
            }
            assertTrue(System.nanoTime() < deadline, "breaker did not recover");
            Thread.sleep(500L);
        }
        assertEquals(DatabaseStatus.UP, storage.health().status());
    }

    private DefaultDatabaseService service(SqlDialect dialect, ProfileSettings.SchemaMode schema) {
        return service(profile(dialect, schema).build());
    }

    private DefaultDatabaseService service(ProfileSettings profile) {
        Map<SqlDialect, String> drivers = new EnumMap<SqlDialect, String>(SqlDialect.class);
        drivers.put(SqlDialect.POSTGRESQL, "org.postgresql.Driver");
        drivers.put(SqlDialect.MYSQL, "com.mysql.cj.jdbc.Driver");
        drivers.put(SqlDialect.MARIADB, "org.mariadb.jdbc.Driver");
        JdbcDatabaseContainer<?> container = container(profile.engine());
        DefaultDatabaseService service = new DefaultDatabaseService(
                DataSettingsSource.fixed(DataSettings.of(Collections.singletonMap("net", profile),
                        Collections.<String, String>emptyMap())),
                DatabaseDriverSource.fromClassNames(getClass().getClassLoader(), drivers),
                reference -> GCoreResult.success(SecretValue.of(container.getPassword().toCharArray())),
                directory, problem -> { });
        services.add(service);
        return service;
    }

    private ProfileSettings.Builder profile(SqlDialect dialect, ProfileSettings.SchemaMode schema) {
        JdbcDatabaseContainer<?> container = container(dialect);
        int port = dialect == SqlDialect.POSTGRESQL ? 5432 : 3306;
        return ProfileSettings.builder(dialect)
                .host(container.getHost())
                .port(container.getMappedPort(port))
                .database(container.getDatabaseName())
                .username(container.getUsername())
                .password("${SECRET:container}")
                .schemaMode(schema)
                .poolMaxSize(4);
    }

    private JdbcDatabaseContainer<?> container(SqlDialect dialect) {
        switch (dialect) {
            case POSTGRESQL: return postgres;
            case MYSQL: return mysql;
            default: return mariadb;
        }
    }

    private static String owner(SqlDialect dialect, ProfileSettings.SchemaMode schema, String suffix) {
        return dialect.name().toLowerCase() + (schema == ProfileSettings.SchemaMode.PER_PLUGIN
                ? "_pp_" : "_") + suffix;
    }

    private static DatabaseDefinition definition(String owner, String... scripts) {
        DatabaseDefinition.Builder builder = DatabaseDefinition.builder(owner);
        for (int index = 0; index < scripts.length; index++) {
            builder.migration(index + 1, "v" + (index + 1),
                    MigrationScript.common(scripts[index].replace("demo_mixes", owner + "_mixes")));
        }
        return builder.build();
    }

    private static int count(Connection connection, String sql) throws SQLException {
        try (Statement statement = connection.createStatement();
                ResultSet resultSet = statement.executeQuery(sql)) {
            resultSet.next();
            return resultSet.getInt(1);
        }
    }

    private static <T> T get(CompletionStage<T> stage) throws Exception {
        return stage.toCompletableFuture().get(60, TimeUnit.SECONDS);
    }

    private static DatabaseException failure(CompletionStage<?> stage) {
        ExecutionException failure = assertThrows(ExecutionException.class,
                () -> stage.toCompletableFuture().get(60, TimeUnit.SECONDS));
        assertTrue(failure.getCause() instanceof DatabaseException, String.valueOf(failure.getCause()));
        return (DatabaseException) failure.getCause();
    }

    private static Throwable failureOrNull(CompletionStage<?> stage) throws InterruptedException {
        try {
            stage.toCompletableFuture().get(60, TimeUnit.SECONDS);
            return null;
        } catch (ExecutionException failed) {
            return failed.getCause();
        } catch (java.util.concurrent.TimeoutException stuck) {
            return stuck;
        }
    }
}
