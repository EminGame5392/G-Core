// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.integration;

import java.nio.file.Path;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import xyz.gortex.gmcplugins.core.GCoreApi;
import xyz.gortex.gmcplugins.core.GCoreServiceKeys;
import xyz.gortex.gmcplugins.core.data.DatabaseService;
import xyz.gortex.gmcplugins.core.data.SqlDialect;
import xyz.gortex.gmcplugins.core.data.internal.DataModule;
import xyz.gortex.gmcplugins.core.data.internal.DataSettings;
import xyz.gortex.gmcplugins.core.data.internal.DataSettingsSource;
import xyz.gortex.gmcplugins.core.data.internal.DefaultDatabaseService;
import xyz.gortex.gmcplugins.core.data.spi.DatabaseDriverSource;
import xyz.gortex.gmcplugins.core.platform.GCoreBootstrap;
import xyz.gortex.gmcplugins.core.platform.PlatformContext;
import xyz.gortex.gmcplugins.core.platform.PlatformIdentity;
import xyz.gortex.gmcplugins.core.platform.PlatformLogger;
import xyz.gortex.gmcplugins.core.result.GCoreProblem;

/** One simulated server: its own G-Core runtime over a shared data directory. */
final class PhaseFourHarness implements AutoCloseable {
    private final List<GCoreProblem> problems = new CopyOnWriteArrayList<GCoreProblem>();
    private final GCoreBootstrap bootstrap;
    private final GCoreApi api;

    private PhaseFourHarness(Path dataDirectory, DataSettings settings) {
        Map<SqlDialect, String> drivers = new EnumMap<SqlDialect, String>(SqlDialect.class);
        drivers.put(SqlDialect.SQLITE, "org.sqlite.JDBC");
        DefaultDatabaseService service = new DefaultDatabaseService(
                DataSettingsSource.fixed(settings),
                DatabaseDriverSource.fromClassNames(getClass().getClassLoader(), drivers),
                reference -> {
                    throw new IllegalStateException("SQLite profiles have no secrets");
                },
                dataDirectory, problems::add);
        bootstrap = new GCoreBootstrap(context(), Collections.singletonList(new DataModule(service)));
        api = bootstrap.start();
    }

    static PhaseFourHarness start(Path dataDirectory, DataSettings settings) {
        return new PhaseFourHarness(dataDirectory, settings);
    }

    DatabaseService database() {
        return api.services().require(GCoreServiceKeys.DATABASE);
    }

    List<GCoreProblem> problems() {
        return problems;
    }

    @Override
    public void close() {
        bootstrap.close();
    }

    private static PlatformContext context() {
        PlatformLogger logger = new PlatformLogger() {
            @Override public void info(String message) {
            }
            @Override public void warn(String message, Throwable cause) {
            }
            @Override public void error(String message, Throwable cause) {
            }
        };
        return PlatformContext.of(PlatformIdentity.of("phase-4-test", "1.0"), logger,
                api -> () -> { });
    }
}
