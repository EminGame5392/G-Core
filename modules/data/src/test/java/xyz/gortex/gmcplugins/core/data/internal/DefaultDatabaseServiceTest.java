// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.data.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import xyz.gortex.gmcplugins.core.GCoreServiceKeys;
import xyz.gortex.gmcplugins.core.config.SecretValue;
import xyz.gortex.gmcplugins.core.data.DatabaseDefinition;
import xyz.gortex.gmcplugins.core.data.DatabaseException;
import xyz.gortex.gmcplugins.core.data.DatabaseOptions;
import xyz.gortex.gmcplugins.core.data.DatabaseRegistration;
import xyz.gortex.gmcplugins.core.data.DatabaseStatus;
import xyz.gortex.gmcplugins.core.data.SqlDialect;
import xyz.gortex.gmcplugins.core.data.spi.DatabaseDriverSource;
import xyz.gortex.gmcplugins.core.result.GCoreProblem;
import xyz.gortex.gmcplugins.core.result.GCoreResult;

class DefaultDatabaseServiceTest {
    @TempDir
    Path directory;

    private final List<GCoreProblem> problems = new ArrayList<GCoreProblem>();
    private final List<DefaultDatabaseService> services = new ArrayList<DefaultDatabaseService>();

    @AfterEach
    void closeServices() {
        for (DefaultDatabaseService service : services) {
            service.close();
        }
    }

    @Test
    void opensMigratesAndRunsTransactions() throws Exception {
        DefaultDatabaseService service = service(DataSettings.defaults(), sqliteDrivers());
        DatabaseRegistration registration = get(service.open(definition()));
        assertEquals("demo", registration.ownerId());
        assertEquals("default", registration.profile());
        assertEquals(SqlDialect.SQLITE, registration.dialect());
        assertEquals("demo_items", registration.table("items"));
        assertThrows(IllegalArgumentException.class, () -> registration.table("Bad"));

        Integer inserted = get(registration.transaction(session -> {
            assertEquals(SqlDialect.SQLITE, session.dialect());
            try (PreparedStatement insert = session.connection().prepareStatement(
                    "INSERT INTO " + session.table("items") + " (name) VALUES (?)")) {
                insert.setString(1, "potion");
                return insert.executeUpdate();
            }
        }));
        assertEquals(Integer.valueOf(1), inserted);

        Connection[] leaked = new Connection[1];
        RuntimeException rollback = new IllegalStateException("rollback me");
        ExecutionException failed = assertThrows(ExecutionException.class,
                () -> registration.transaction(session -> {
                    leaked[0] = session.connection();
                    try (PreparedStatement insert = session.connection().prepareStatement(
                            "INSERT INTO demo_items (name) VALUES ('lost')")) {
                        insert.executeUpdate();
                    }
                    throw rollback;
                }).toCompletableFuture().get(5, TimeUnit.SECONDS));
        assertSame(rollback, failed.getCause());
        assertTrue(leaked[0].isClosed());
        assertThrows(SQLException.class, leaked[0]::createStatement);

        Integer rows = get(registration.transaction(session -> count(session.connection()),
                DatabaseOptions.defaults().withReadOnly(true).withTimeout(Duration.ofSeconds(5))));
        assertEquals(Integer.valueOf(1), rows);
        DatabaseException readOnly = failure(registration.transaction(session -> {
            try (PreparedStatement insert = session.connection().prepareStatement(
                    "INSERT INTO demo_items (name) VALUES ('x')")) {
                return insert.executeUpdate();
            }
        }, DatabaseOptions.defaults().withReadOnly(true)));
        assertEquals(DatabaseException.SQL, readOnly.code());

        DatabaseException manual = failure(registration.transaction(session -> {
            session.connection().commit();
            return 0;
        }));
        assertEquals(DatabaseException.SQL, manual.code());
        assertEquals(DatabaseStatus.UP, registration.health().status());

        registration.close();
        registration.close();
        assertEquals(DatabaseException.CLOSED,
                failure(registration.transaction(session -> 1)).code());
        DatabaseRegistration reopened = get(service.open(definition()));
        assertEquals(Integer.valueOf(1), get(reopened.transaction(session -> count(session.connection()))));
    }

    @Test
    void reportsConfigurationProblems() throws Exception {
        Map<String, ProfileSettings> profiles = new LinkedHashMap<String, ProfileSettings>();
        profiles.put("net", ProfileSettings.builder(SqlDialect.MYSQL).username("u")
                .password("${SECRET:missing}").build());
        profiles.put("pg", ProfileSettings.builder(SqlDialect.POSTGRESQL).username("u").build());
        DataSettings settings = DataSettings.of(profiles, Collections.singletonMap("mapped", "net"));
        DefaultDatabaseService service = service(settings, dialect -> dialect == SqlDialect.MYSQL
                ? Optional.<java.sql.Driver>of(new ConnectionProvidersTest.NullDriver())
                : sqliteDrivers().driver(dialect));

        assertEquals(DatabaseException.PROFILE_UNKNOWN, failure(service.open(
                DatabaseDefinition.builder("demo").profile("absent").build())).code());
        assertEquals(DatabaseException.DRIVER_MISSING, failure(service.open(
                DatabaseDefinition.builder("demo").profile("pg").build())).code());
        DatabaseException secret = failure(service.open(DatabaseDefinition.builder("mapped").build()));
        assertEquals(DatabaseException.CONFIG_INVALID, secret.code());
        assertEquals("CONFIG_SECRET_MISSING", secret.problem().context().get("reason"));

        DefaultDatabaseService broken = new DefaultDatabaseService(() -> {
            throw new IllegalStateException("no settings");
        }, sqliteDrivers(), reference -> GCoreResult.failure(
                GCoreProblem.of("CONFIG_SECRET_MISSING", "x")), directory, problems::add);
        services.add(broken);
        assertEquals(DatabaseException.CONFIG_INVALID, failure(broken.open(definition())).code());
        CompletableFuture<DataSettings> failedStage = new CompletableFuture<DataSettings>();
        failedStage.completeExceptionally(new IllegalStateException("invalid yaml"));
        DefaultDatabaseService rejected = new DefaultDatabaseService(() -> failedStage,
                sqliteDrivers(), reference -> null, directory, problems::add);
        services.add(rejected);
        assertEquals(DatabaseException.CONFIG_INVALID, failure(rejected.open(definition())).code());
    }

    @Test
    void resolvesSecretsWithoutKeepingThem() throws Exception {
        Map<String, ProfileSettings> profiles = Collections.singletonMap("net",
                ProfileSettings.builder(SqlDialect.MYSQL).username("u").password("${ENV:DB}").build());
        char[][] seen = new char[1][];
        ConnectionProviderFactory capture = (profile, settings, driver, password, base) -> {
            seen[0] = password;
            assertEquals("pw", new String(password));
            return new FakeJdbc.Provider(new FakeJdbc((sql, p) -> sql.startsWith("SELECT GET_LOCK")
                    ? FakeJdbc.rows(new Object[] {1L}) : FakeJdbc.none()).connection());
        };
        DefaultDatabaseService service = new DefaultDatabaseService(
                DataSettingsSource.fixed(DataSettings.of(profiles, Collections.<String, String>emptyMap())),
                dialect -> Optional.of(new ConnectionProvidersTest.NullDriver()),
                reference -> GCoreResult.success(SecretValue.of("pw".toCharArray())),
                directory, problems::add, capture, System::nanoTime, System::currentTimeMillis,
                Duration.ofSeconds(1));
        services.add(service);
        DatabaseRegistration registration = get(service.open(
                DatabaseDefinition.builder("demo").profile("net").build()));
        assertEquals(SqlDialect.MYSQL, registration.dialect());
        assertEquals("\0\0", new String(seen[0]));
    }

    @Test
    void ownerHasOneRegistrationAndCloseStopsEverything() throws Exception {
        CompletableFuture<DataSettings> pending = new CompletableFuture<DataSettings>();
        DefaultDatabaseService service = new DefaultDatabaseService(() -> pending,
                sqliteDrivers(), reference -> null, directory, problems::add);
        services.add(service);
        CompletionStage<DatabaseRegistration> first = service.open(definition());
        assertEquals(DatabaseException.OWNER_OPEN, failure(service.open(definition())).code());
        pending.complete(DataSettings.defaults());
        DatabaseRegistration registration = get(first);

        CountDownLatch started = new CountDownLatch(1);
        CompletionStage<Integer> slow = registration.transaction(session -> {
            started.countDown();
            return 1;
        });
        assertTrue(started.await(5, TimeUnit.SECONDS));
        assertEquals(Integer.valueOf(1), get(slow));
        service.close();
        service.close();
        assertEquals(DatabaseException.CLOSED, failure(registration.transaction(session -> 1)).code());
        assertEquals(DatabaseException.CLOSED, failure(service.open(definition())).code());
    }

    @Test
    void closeDuringOpenFailsTheRegistration() throws Exception {
        CompletableFuture<DataSettings> pending = new CompletableFuture<DataSettings>();
        DefaultDatabaseService service = new DefaultDatabaseService(() -> pending,
                sqliteDrivers(), reference -> null, directory, problems::add);
        CompletionStage<DatabaseRegistration> opening = service.open(definition());
        service.close();
        pending.complete(DataSettings.defaults());
        assertEquals(DatabaseException.CLOSED, failure(opening).code());
    }

    @Test
    void moduleRegistersAndStopsTheService() throws Exception {
        DefaultDatabaseService service = service(DataSettings.defaults(), sqliteDrivers());
        DataModule module = new DataModule(service);
        assertEquals("g-core-data", module.descriptor().id().value());
        assertThrows(IllegalStateException.class, module::start);
        xyz.gortex.gmcplugins.core.runtime.service.MutableServiceRegistry registry =
                new xyz.gortex.gmcplugins.core.runtime.service.MutableServiceRegistry();
        xyz.gortex.gmcplugins.core.runtime.module.ModuleRuntime runtime =
                new xyz.gortex.gmcplugins.core.runtime.module.ModuleRuntime(
                        Collections.singletonList(module), registry);
        runtime.start();
        assertSame(service, registry.find(GCoreServiceKeys.DATABASE).get());
        assertThrows(IllegalStateException.class, module::start);
        runtime.close();
        assertEquals(DatabaseException.CLOSED, failure(service.open(definition())).code());
    }

    private DefaultDatabaseService service(DataSettings settings, DatabaseDriverSource drivers) {
        DefaultDatabaseService service = new DefaultDatabaseService(
                DataSettingsSource.fixed(settings), drivers, reference -> GCoreResult.failure(
                        GCoreProblem.of("CONFIG_SECRET_MISSING", "gcore.error.config")),
                directory, problems::add);
        services.add(service);
        return service;
    }

    static DatabaseDriverSource sqliteDrivers() {
        Map<SqlDialect, String> names = new EnumMap<SqlDialect, String>(SqlDialect.class);
        names.put(SqlDialect.SQLITE, "org.sqlite.JDBC");
        return DatabaseDriverSource.fromClassNames(DefaultDatabaseServiceTest.class.getClassLoader(), names);
    }

    static DatabaseDefinition definition() {
        return DatabaseDefinition.builder("demo")
                .migration(1, "items", xyz.gortex.gmcplugins.core.data.MigrationScript.common(
                        "CREATE TABLE demo_items (id INTEGER PRIMARY KEY, name TEXT NOT NULL)"))
                .build();
    }

    private static int count(Connection connection) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT COUNT(*) FROM demo_items");
                ResultSet resultSet = statement.executeQuery()) {
            resultSet.next();
            return resultSet.getInt(1);
        }
    }

    static <T> T get(CompletionStage<T> stage) throws Exception {
        return stage.toCompletableFuture().get(10, TimeUnit.SECONDS);
    }

    static DatabaseException failure(CompletionStage<?> stage) {
        ExecutionException failure = assertThrows(ExecutionException.class,
                () -> stage.toCompletableFuture().get(10, TimeUnit.SECONDS));
        assertTrue(failure.getCause() instanceof DatabaseException, String.valueOf(failure.getCause()));
        return (DatabaseException) failure.getCause();
    }

    @Test
    void errorsTranslateWrappedFailures() {
        SQLException sql = new SQLException("x", "42S02");
        Throwable translated = DatabaseErrors.translate(new java.util.concurrent.CompletionException(sql));
        assertEquals(DatabaseException.SQL, ((DatabaseException) translated).code());
        assertSame(sql, translated.getCause());
        assertTrue(DatabaseErrors.isConnectionFailure(
                new SQLException("x", null, new java.sql.SQLTransientConnectionException())));
        assertFalse(DatabaseErrors.isConnectionFailure(new SQLException("x", (String) null)));
        assertEquals("gcore.error.database.db-timeout",
                DatabaseErrors.of(DatabaseException.TIMEOUT).problem().messageKey());
    }
}
