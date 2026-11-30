// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.data;

import java.util.Objects;
import xyz.gortex.gmcplugins.core.result.GCoreProblem;

/** Expected database failure with a stable problem code. */
public final class DatabaseException extends RuntimeException {
    public static final String UNAVAILABLE = "DB_UNAVAILABLE";
    public static final String CIRCUIT_OPEN = "DB_CIRCUIT_OPEN";
    public static final String QUEUE_FULL = "DB_QUEUE_FULL";
    public static final String TIMEOUT = "DB_TIMEOUT";
    public static final String CLOSED = "DB_CLOSED";
    public static final String DRIVER_MISSING = "DB_DRIVER_MISSING";
    public static final String PROFILE_UNKNOWN = "DB_PROFILE_UNKNOWN";
    public static final String CONFIG_INVALID = "DB_CONFIG_INVALID";
    public static final String OWNER_OPEN = "DB_OWNER_OPEN";
    public static final String MIGRATION_CHECKSUM = "DB_MIGRATION_CHECKSUM";
    public static final String MIGRATION_FAILED = "DB_MIGRATION_FAILED";
    public static final String MIGRATION_DIRTY = "DB_MIGRATION_DIRTY";
    public static final String MIGRATION_FUTURE = "DB_MIGRATION_FUTURE";
    public static final String LOCK_TIMEOUT = "DB_LOCK_TIMEOUT";
    public static final String SQL = "DB_SQL";

    private static final long serialVersionUID = 1L;

    private final transient GCoreProblem problem;

    public DatabaseException(GCoreProblem problem, Throwable cause) {
        super(Objects.requireNonNull(problem, "problem").code(), cause);
        this.problem = problem;
    }

    public GCoreProblem problem() {
        return problem;
    }

    public String code() {
        return problem.code();
    }
}
