// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.data;

import java.util.Objects;

/** Redacted health snapshot of a database profile. */
public final class DatabaseHealth {
    private final DatabaseStatus status;
    private final int queuedOperations;
    private final int activeConnections;

    private DatabaseHealth(DatabaseStatus status, int queuedOperations, int activeConnections) {
        this.status = Objects.requireNonNull(status, "status");
        if (queuedOperations < 0 || activeConnections < 0) {
            throw new IllegalArgumentException("counters must not be negative");
        }
        this.queuedOperations = queuedOperations;
        this.activeConnections = activeConnections;
    }

    public static DatabaseHealth of(
            DatabaseStatus status, int queuedOperations, int activeConnections) {
        return new DatabaseHealth(status, queuedOperations, activeConnections);
    }

    public DatabaseStatus status() {
        return status;
    }

    public int queuedOperations() {
        return queuedOperations;
    }

    public int activeConnections() {
        return activeConnections;
    }

    @Override
    public String toString() {
        return "DatabaseHealth{" + status + ", queued=" + queuedOperations
                + ", active=" + activeConnections + '}';
    }
}
