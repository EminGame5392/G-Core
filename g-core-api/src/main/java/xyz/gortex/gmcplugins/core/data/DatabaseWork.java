// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.data;

import java.sql.SQLException;

/**
 * Unit of JDBC work executed inside one G-Core managed transaction.
 *
 * @param <T> result type
 */
@FunctionalInterface
public interface DatabaseWork<T> {
    /**
     * Runs on a database worker thread, never on the game thread.
     *
     * @param session transaction session, valid only during this call
     * @return result passed to the returned stage
     * @throws SQLException to roll the transaction back
     */
    T run(DatabaseSession session) throws SQLException;
}
