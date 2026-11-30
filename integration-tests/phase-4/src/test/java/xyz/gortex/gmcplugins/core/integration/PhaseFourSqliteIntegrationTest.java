// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import xyz.gortex.gmcplugins.core.data.DatabaseDefinition;
import xyz.gortex.gmcplugins.core.data.DatabaseException;
import xyz.gortex.gmcplugins.core.data.DatabaseRegistration;
import xyz.gortex.gmcplugins.core.data.MigrationScript;
import xyz.gortex.gmcplugins.core.data.internal.DataSettings;
import xyz.gortex.gmcplugins.core.data.internal.ProfileSettings;
import xyz.gortex.gmcplugins.core.data.SqlDialect;

class PhaseFourSqliteIntegrationTest {
    private static final String CREATE = "CREATE TABLE galchemist_mixes ("
            + "id INTEGER PRIMARY KEY, player TEXT NOT NULL, potions INTEGER NOT NULL);";
    private static final String SEED = "INSERT INTO galchemist_mixes (player, potions)"
            + " VALUES ('seed', 1);";

    @TempDir
    Path directory;

    @Test
    void concurrentServersApplyMigrationOnceAndChecksumChangeKeepsData() throws Exception {
        try (PhaseFourHarness first = PhaseFourHarness.start(directory, DataSettings.defaults());
                PhaseFourHarness second = PhaseFourHarness.start(directory, DataSettings.defaults())) {
            CompletionStage<DatabaseRegistration> left = first.database().open(definition(CREATE, SEED));
            CompletionStage<DatabaseRegistration> right = second.database().open(definition(CREATE, SEED));
            DatabaseRegistration a = get(left);
            DatabaseRegistration b = get(right);
            assertEquals(Integer.valueOf(1), get(a.transaction(session -> count(session.connection(),
                    "SELECT COUNT(*) FROM " + session.table("mixes")))));
            assertEquals(Integer.valueOf(2), get(b.transaction(session -> count(session.connection(),
                    "SELECT COUNT(*) FROM gcore_schema_history WHERE owner_id = 'galchemist'"))));
        }

        try (PhaseFourHarness restarted = PhaseFourHarness.start(directory, DataSettings.defaults())) {
            DatabaseException changed = failure(restarted.database().open(
                    definition(CREATE, SEED.replace("1)", "2)"))));
            assertEquals(DatabaseException.MIGRATION_CHECKSUM, changed.code());
            assertEquals("2", changed.problem().context().get("version"));
        }
        assertEquals(1, countDirect("SELECT COUNT(*) FROM galchemist_mixes WHERE potions = 1"));
        assertEquals(0, countDirect("SELECT COUNT(*) FROM galchemist_mixes WHERE potions = 2"));
    }

    @Test
    void transactionsCommitRollBackAndOverflowFailFast() throws Exception {
        ProfileSettings tiny = ProfileSettings.builder(SqlDialect.SQLITE).file("data/tiny.db")
                .queueCapacity(1).build();
        DataSettings settings = DataSettings.of(Collections.singletonMap("tiny", tiny),
                Collections.singletonMap("galchemist", "tiny"));
        try (PhaseFourHarness server = PhaseFourHarness.start(directory, settings)) {
            DatabaseRegistration storage = get(server.database().open(definition(CREATE)));
            assertEquals("tiny", storage.profile());
            get(storage.transaction(session -> insert(session.connection(), "kept")));
            IllegalStateException cause = new IllegalStateException("abort mix");
            ExecutionException rolledBack = assertThrows(ExecutionException.class,
                    () -> storage.transaction(session -> {
                        insert(session.connection(), "lost");
                        throw cause;
                    }).toCompletableFuture().get(10, TimeUnit.SECONDS));
            assertSame(cause, rolledBack.getCause());

            CountDownLatch started = new CountDownLatch(1);
            CountDownLatch release = new CountDownLatch(1);
            CompletionStage<Integer> blocking = storage.transaction(session -> {
                started.countDown();
                awaitUnchecked(release);
                return 1;
            });
            assertTrue(started.await(10, TimeUnit.SECONDS));
            CompletionStage<Integer> queued = storage.transaction(session -> 2);
            assertEquals(DatabaseException.QUEUE_FULL,
                    failure(storage.transaction(session -> 3)).code());
            release.countDown();
            assertEquals(Integer.valueOf(1), get(blocking));
            assertEquals(Integer.valueOf(2), get(queued));
            assertEquals(Integer.valueOf(1), get(storage.transaction(session -> count(
                    session.connection(), "SELECT COUNT(*) FROM galchemist_mixes"))));
        }
    }

    @Test
    void stoppingCoreFailsQueuedWorkAndRejectsNewWork() throws Exception {
        List<CompletionStage<Integer>> queued = new ArrayList<CompletionStage<Integer>>();
        DatabaseRegistration storage;
        CountDownLatch release = new CountDownLatch(1);
        PhaseFourHarness server = PhaseFourHarness.start(directory, DataSettings.defaults());
        storage = get(server.database().open(definition(CREATE)));
        CountDownLatch started = new CountDownLatch(1);
        CompletionStage<Integer> running = storage.transaction(session -> {
            started.countDown();
            awaitUnchecked(release);
            return insert(session.connection(), "finished");
        });
        assertTrue(started.await(10, TimeUnit.SECONDS));
        for (int index = 0; index < 3; index++) {
            queued.add(storage.transaction(session -> 0));
        }
        CompletableFuture<Void> stop = CompletableFuture.runAsync(server::close);
        Thread.sleep(200L);
        release.countDown();
        stop.get(15, TimeUnit.SECONDS);
        assertEquals(Integer.valueOf(1), get(running));
        for (CompletionStage<Integer> stage : queued) {
            assertEquals(DatabaseException.CLOSED, failure(stage).code());
        }
        assertEquals(DatabaseException.CLOSED, failure(storage.transaction(session -> 0)).code());
        assertEquals(1, countDirect("SELECT COUNT(*) FROM galchemist_mixes"));
    }

    private static DatabaseDefinition definition(String... scripts) {
        DatabaseDefinition.Builder builder = DatabaseDefinition.builder("galchemist");
        for (int index = 0; index < scripts.length; index++) {
            builder.migration(index + 1, "v" + (index + 1), MigrationScript.common(scripts[index]));
        }
        return builder.build();
    }

    private static int insert(Connection connection, String player) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO galchemist_mixes (player, potions) VALUES (?, 3)")) {
            statement.setString(1, player);
            return statement.executeUpdate();
        }
    }

    private static int count(Connection connection, String sql) throws SQLException {
        try (Statement statement = connection.createStatement();
                ResultSet resultSet = statement.executeQuery(sql)) {
            resultSet.next();
            return resultSet.getInt(1);
        }
    }

    private int countDirect(String sql) throws SQLException {
        try (Connection connection = DriverManager.getConnection(
                "jdbc:sqlite:" + directory.resolve("data/gcore.db"))) {
            return count(connection, sql);
        }
    }

    private static void awaitUnchecked(CountDownLatch latch) {
        try {
            if (!latch.await(10, TimeUnit.SECONDS)) {
                throw new IllegalStateException("latch timed out");
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(interrupted);
        }
    }

    private static <T> T get(CompletionStage<T> stage) throws Exception {
        return stage.toCompletableFuture().get(15, TimeUnit.SECONDS);
    }

    private static DatabaseException failure(CompletionStage<?> stage) {
        ExecutionException failure = assertThrows(ExecutionException.class,
                () -> stage.toCompletableFuture().get(15, TimeUnit.SECONDS));
        assertTrue(failure.getCause() instanceof DatabaseException, String.valueOf(failure.getCause()));
        return (DatabaseException) failure.getCause();
    }
}
