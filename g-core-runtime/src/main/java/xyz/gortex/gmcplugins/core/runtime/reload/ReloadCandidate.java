// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.runtime.reload;

import java.util.Objects;

/** Prepared state owned by one reload participant. */
public interface ReloadCandidate {
    RevisionKey<?> key();

    Object value();

    static <T> ReloadCandidate of(RevisionKey<T> key, T value) {
        return new ImmutableReloadCandidate(
                Objects.requireNonNull(key, "key"),
                Objects.requireNonNull(value, "value"));
    }
}

final class ImmutableReloadCandidate implements ReloadCandidate {
    private final RevisionKey<?> key;
    private final Object value;

    ImmutableReloadCandidate(RevisionKey<?> key, Object value) {
        if (!key.type().isInstance(value)) {
            throw new IllegalArgumentException(
                    "value for " + key.id() + " must be " + key.type().getName());
        }
        this.key = key;
        this.value = value;
    }

    @Override
    public RevisionKey<?> key() {
        return key;
    }

    @Override
    public Object value() {
        return value;
    }
}
