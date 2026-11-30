// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.data.internal;

import java.sql.Connection;
import java.sql.SQLException;

/**
 * Connection source of one profile. All methods except {@link #abort}, {@link #active}
 * and {@link #close} are called only from the profile's worker threads.
 */
interface ConnectionProvider extends AutoCloseable {
    Connection acquire() throws SQLException;

    /**
     * Starts a transaction on an acquired connection.
     *
     * @param connection acquired connection
     * @param readOnly whether the work only reads
     * @throws SQLException when the transaction cannot start
     */
    void begin(Connection connection, boolean readOnly) throws SQLException;

    void commit(Connection connection) throws SQLException;

    void rollback(Connection connection) throws SQLException;

    /**
     * Returns a connection after use.
     *
     * @param connection acquired connection
     * @param broken whether the connection must not be reused
     */
    void release(Connection connection, boolean broken);

    /**
     * Best-effort interruption of work running on a connection, called from another thread.
     *
     * @param connection connection in use
     */
    void abort(Connection connection);

    int active();

    @Override
    void close();
}
