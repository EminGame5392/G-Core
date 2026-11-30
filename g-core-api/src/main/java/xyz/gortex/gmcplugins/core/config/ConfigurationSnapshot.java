// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.config;

import java.util.Objects;

/** Immutable typed configuration snapshot. */
public final class ConfigurationSnapshot<T> {
    private final T value;
    private final long revision;
    private final int schemaVersion;

    private ConfigurationSnapshot(T value, long revision, int schemaVersion) {
        this.value = Objects.requireNonNull(value, "value");
        if (revision < 0) {
            throw new IllegalArgumentException("revision must not be negative");
        }
        if (schemaVersion < 1) {
            throw new IllegalArgumentException("schemaVersion must be positive");
        }
        this.revision = revision;
        this.schemaVersion = schemaVersion;
    }

    public static <T> ConfigurationSnapshot<T> of(T value, long revision, int schemaVersion) {
        return new ConfigurationSnapshot<T>(value, revision, schemaVersion);
    }

    public T value() {
        return value;
    }

    public long revision() {
        return revision;
    }

    public int schemaVersion() {
        return schemaVersion;
    }
}
