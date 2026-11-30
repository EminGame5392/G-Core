// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.data;

import java.time.Duration;
import java.util.Objects;
import java.util.Optional;

/** Per-transaction options. */
public final class DatabaseOptions {
    private static final DatabaseOptions DEFAULTS = new DatabaseOptions(null, false);

    private final Duration timeout;
    private final boolean readOnly;

    private DatabaseOptions(Duration timeout, boolean readOnly) {
        this.timeout = timeout;
        this.readOnly = readOnly;
    }

    public static DatabaseOptions defaults() {
        return DEFAULTS;
    }

    /**
     * Sets the operation timeout, measured from submission and including queue time.
     *
     * @param value positive timeout
     * @return changed options
     */
    public DatabaseOptions withTimeout(Duration value) {
        Objects.requireNonNull(value, "timeout");
        if (value.isZero() || value.isNegative()) {
            throw new IllegalArgumentException("timeout must be positive");
        }
        return new DatabaseOptions(value, readOnly);
    }

    public DatabaseOptions withReadOnly(boolean value) {
        return new DatabaseOptions(timeout, value);
    }

    /**
     * Returns the explicit timeout.
     *
     * @return timeout, or empty for the profile's {@code operation-timeout}
     */
    public Optional<Duration> timeout() {
        return Optional.ofNullable(timeout);
    }

    public boolean readOnly() {
        return readOnly;
    }
}
