// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.data.internal;

import java.nio.file.Path;
import java.sql.Driver;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import xyz.gortex.gmcplugins.core.config.SecretValue;
import xyz.gortex.gmcplugins.core.data.DatabaseDefinition;
import xyz.gortex.gmcplugins.core.data.DatabaseException;
import xyz.gortex.gmcplugins.core.data.DatabaseRegistration;
import xyz.gortex.gmcplugins.core.data.DatabaseService;
import xyz.gortex.gmcplugins.core.data.spi.DatabaseDriverSource;
import xyz.gortex.gmcplugins.core.result.GCoreProblem;
import xyz.gortex.gmcplugins.core.result.GCoreResult;

/**
 * Data service: profiles start lazily on first use and keep their settings until the
 * service stops; reloading {@code databases.yml} does not rebuild an open pool.
 */
public final class DefaultDatabaseService implements DatabaseService, AutoCloseable {
    static final Duration SHUTDOWN_GRACE = Duration.ofSeconds(10);
    private static final Object PENDING = new Object();

    private final DataSettingsSource settingsSource;
    private final DatabaseDriverSource drivers;
    private final SecretResolver secrets;
    private final Path baseDirectory;
    private final Consumer<GCoreProblem> diagnostics;
    private final ConnectionProviderFactory providers;
    private final LongSupplier nanoClock;
    private final LongSupplier wallClock;
    private final Duration shutdownGrace;
    private final ScheduledThreadPoolExecutor timer;
    private final Map<String, ProfileRuntime> profiles = new LinkedHashMap<String, ProfileRuntime>();
    private final Map<String, Object> owners = new HashMap<String, Object>();
    private boolean closed;

    public DefaultDatabaseService(
            DataSettingsSource settingsSource,
            DatabaseDriverSource drivers,
            SecretResolver secrets,
            Path baseDirectory,
            Consumer<GCoreProblem> diagnostics) {
        this(settingsSource, drivers, secrets, baseDirectory, diagnostics,
                ConnectionProviderFactory.standard(), System::nanoTime,
                System::currentTimeMillis, SHUTDOWN_GRACE);
    }

    DefaultDatabaseService(
            DataSettingsSource settingsSource,
            DatabaseDriverSource drivers,
            SecretResolver secrets,
            Path baseDirectory,
            Consumer<GCoreProblem> diagnostics,
            ConnectionProviderFactory providers,
            LongSupplier nanoClock,
            LongSupplier wallClock,
            Duration shutdownGrace) {
        this.settingsSource = Objects.requireNonNull(settingsSource, "settingsSource");
        this.drivers = Objects.requireNonNull(drivers, "drivers");
        this.secrets = Objects.requireNonNull(secrets, "secrets");
        this.baseDirectory = Objects.requireNonNull(baseDirectory, "baseDirectory");
        this.diagnostics = Objects.requireNonNull(diagnostics, "diagnostics");
        this.providers = Objects.requireNonNull(providers, "providers");
        this.nanoClock = Objects.requireNonNull(nanoClock, "nanoClock");
        this.wallClock = Objects.requireNonNull(wallClock, "wallClock");
        this.shutdownGrace = Objects.requireNonNull(shutdownGrace, "shutdownGrace");
        this.timer = new ScheduledThreadPoolExecutor(1, DaemonThreads.factory("gcore-db-timer"));
        this.timer.setRemoveOnCancelPolicy(true);
    }

    @Override
    public CompletionStage<DatabaseRegistration> open(DatabaseDefinition definition) {
        Objects.requireNonNull(definition, "definition");
        String owner = definition.ownerId();
        CompletableFuture<DatabaseRegistration> result =
                new CompletableFuture<DatabaseRegistration>();
        synchronized (this) {
            if (closed) {
                result.completeExceptionally(DatabaseErrors.of(DatabaseException.CLOSED));
                return result;
            }
            if (owners.containsKey(owner)) {
                result.completeExceptionally(DatabaseErrors.of(DatabaseException.OWNER_OPEN,
                        DatabaseErrors.context("owner", owner), null));
                return result;
            }
            owners.put(owner, PENDING);
        }
        CompletionStage<DataSettings> settings;
        try {
            settings = Objects.requireNonNull(settingsSource.settings(), "settings stage");
        } catch (RuntimeException failure) {
            settings = failedSettings(failure);
        }
        settings.whenCompleteAsync((value, failure) -> {
            if (failure != null) {
                fail(owner, result, DatabaseErrors.of(DatabaseException.CONFIG_INVALID, failure));
                return;
            }
            ProfileRuntime runtime;
            try {
                runtime = runtime(value.profileFor(owner, definition.profile()), value);
            } catch (DatabaseException failed) {
                fail(owner, result, failed);
                return;
            }
            MigrationRunner runner = new MigrationRunner(runtime.settings(), runtime.provider(),
                    diagnostics, wallClock, nanoClock);
            runtime.submit((connection, operation) -> runner.migrate(connection, definition), null)
                    .whenComplete((applied, error) -> {
                        if (error != null) {
                            fail(owner, result, error);
                            return;
                        }
                        DefaultDatabaseRegistration registration =
                                new DefaultDatabaseRegistration(this, runtime, owner);
                        synchronized (this) {
                            if (closed) {
                                owners.remove(owner);
                                result.completeExceptionally(
                                        DatabaseErrors.of(DatabaseException.CLOSED));
                                return;
                            }
                            owners.put(owner, registration);
                        }
                        result.complete(registration);
                    });
        }, this::runSetup);
        return result;
    }

    /** Runs profile setup off the caller thread; inline once the timer has stopped. */
    private void runSetup(Runnable task) {
        try {
            timer.execute(task);
        } catch (RejectedExecutionException stopped) {
            task.run();
        }
    }

    private static CompletionStage<DataSettings> failedSettings(Throwable failure) {
        CompletableFuture<DataSettings> failed = new CompletableFuture<DataSettings>();
        failed.completeExceptionally(failure);
        return failed;
    }

    private void fail(String owner, CompletableFuture<DatabaseRegistration> result,
            Throwable failure) {
        synchronized (this) {
            if (owners.get(owner) == PENDING) {
                owners.remove(owner);
            }
        }
        result.completeExceptionally(DatabaseErrors.translate(failure));
    }

    private synchronized ProfileRuntime runtime(String name, DataSettings settings) {
        if (closed) {
            throw DatabaseErrors.of(DatabaseException.CLOSED);
        }
        ProfileRuntime existing = profiles.get(name);
        if (existing != null) {
            return existing;
        }
        ProfileSettings profile = settings.profiles().get(name);
        if (profile == null) {
            throw DatabaseErrors.of(DatabaseException.PROFILE_UNKNOWN,
                    DatabaseErrors.context("profile", name), null);
        }
        Optional<Driver> driver = drivers.driver(profile.engine());
        if (!driver.isPresent()) {
            throw DatabaseErrors.of(DatabaseException.DRIVER_MISSING,
                    DatabaseErrors.context("profile", name, "engine", profile.engine().name()),
                    null);
        }
        char[] password = password(name, profile);
        ConnectionProvider provider;
        try {
            provider = providers.create(name, profile, driver.get(), password, baseDirectory);
        } finally {
            Arrays.fill(password, '\0');
        }
        ProfileRuntime runtime = new ProfileRuntime(name, profile, provider, timer, nanoClock);
        profiles.put(name, runtime);
        return runtime;
    }

    private char[] password(String name, ProfileSettings profile) {
        if (profile.passwordReference().isEmpty()) {
            return new char[0];
        }
        GCoreResult<SecretValue> resolved = secrets.resolve(profile.passwordReference());
        if (!resolved.isSuccess()) {
            throw DatabaseErrors.of(DatabaseException.CONFIG_INVALID, DatabaseErrors.context(
                    "profile", name, "reason", resolved.problem().get().code()), null);
        }
        return resolved.value().get().reveal();
    }

    synchronized void release(String owner, DatabaseRegistration registration) {
        if (owners.get(owner) == registration) {
            owners.remove(owner);
        }
    }

    /**
     * Fails queued work, waits up to 10 s in total for running work and closes the pools in
     * reverse order of opening.
     */
    @Override
    public void close() {
        List<ProfileRuntime> opened;
        synchronized (this) {
            if (closed) {
                return;
            }
            closed = true;
            owners.clear();
            opened = new ArrayList<ProfileRuntime>(profiles.values());
            profiles.clear();
        }
        Collections.reverse(opened);
        long deadline = nanoClock.getAsLong() + shutdownGrace.toNanos();
        for (ProfileRuntime runtime : opened) {
            Duration remaining = Duration.ofNanos(Math.max(0L, deadline - nanoClock.getAsLong()));
            if (!runtime.close(remaining)) {
                diagnostics.accept(GCoreProblem.of("DB_SHUTDOWN_TIMEOUT",
                        "gcore.error.database.db-shutdown-timeout").withContext(
                        DatabaseErrors.context("profile", runtime.name())));
            }
        }
        timer.shutdownNow();
        try {
            timer.awaitTermination(1L, TimeUnit.SECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }
}
