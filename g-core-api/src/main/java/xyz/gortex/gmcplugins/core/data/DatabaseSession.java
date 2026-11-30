// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.data;

import java.sql.Connection;

/** Transaction-scoped access to the owner's storage. */
public interface DatabaseSession {
    /**
     * Returns the managed connection. Commit, rollback, auto-commit changes and close are
     * performed by G-Core; calling them throws {@link java.sql.SQLException}. The connection
     * is unusable after {@link DatabaseWork#run} returns.
     *
     * @return managed connection
     */
    Connection connection();

    SqlDialect dialect();

    /**
     * Returns the physical table name of the owner's logical table.
     *
     * @param logicalName name matching {@link DatabaseDefinition#TABLE_PATTERN}
     * @return prefixed table name, for example {@code galchemist_stats}
     */
    String table(String logicalName);
}
