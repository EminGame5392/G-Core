// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.data;

import java.util.concurrent.CompletionStage;

/** Lifetime of one owner's storage. */
public interface DatabaseRegistration extends AutoCloseable {
    String ownerId();

    /**
     * Returns the profile chosen for this owner by the operator configuration.
     *
     * @return profile name
     */
    String profile();

    SqlDialect dialect();

    /**
     * Returns the physical table name of a logical table.
     *
     * @param logicalName name matching {@link DatabaseDefinition#TABLE_PATTERN}
     * @return prefixed table name
     */
    String table(String logicalName);

    /**
     * Runs work in one transaction with the profile's default options.
     *
     * @param work JDBC work
     * @param <T> result type
     * @return stage completed on a database thread
     */
    <T> CompletionStage<T> transaction(DatabaseWork<T> work);

    /**
     * Runs work in one transaction. Cancelling the returned future before the work starts
     * removes it from the queue; cancelling or timing out a running work rolls it back, but
     * the JDBC driver is not guaranteed to interrupt a running statement.
     *
     * @param work JDBC work
     * @param options transaction options
     * @param <T> result type
     * @return stage completed on a database thread
     */
    <T> CompletionStage<T> transaction(DatabaseWork<T> work, DatabaseOptions options);

    DatabaseHealth health();

    /** Rejects new operations. Already accepted operations still complete. */
    @Override
    void close();
}
