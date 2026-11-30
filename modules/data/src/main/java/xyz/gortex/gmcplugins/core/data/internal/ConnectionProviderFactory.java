// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.data.internal;

import java.nio.file.Path;
import java.sql.Driver;
import xyz.gortex.gmcplugins.core.data.SqlDialect;

/** Creates the connection source of a profile. */
@FunctionalInterface
interface ConnectionProviderFactory {
    ConnectionProvider create(
            String profile, ProfileSettings settings, Driver driver, char[] password,
            Path baseDirectory);

    /** SQLite: one connection with {@code lock-timeout} as busy timeout; others: HikariCP. */
    static ConnectionProviderFactory standard() {
        return (profile, settings, driver, password, baseDirectory) -> {
            JdbcTarget target = JdbcTarget.of(settings, password, baseDirectory);
            if (settings.engine() == SqlDialect.SQLITE) {
                return new SqliteConnectionProvider(driver, target, settings.lockTimeout());
            }
            return new PooledConnectionProvider(profile, settings, driver, target);
        };
    }
}
