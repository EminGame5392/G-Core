// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.runtime.reload;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Optional;

/** Immutable, internally consistent runtime state generation. */
public final class RuntimeRevision {
    private static final RuntimeRevision EMPTY =
            new RuntimeRevision(0L, Collections.<RevisionKey<?>, Object>emptyMap());

    private final long number;
    private final Map<RevisionKey<?>, Object> values;

    private RuntimeRevision(long number, Map<RevisionKey<?>, ?> values) {
        if (number < 0) {
            throw new IllegalArgumentException("number must not be negative");
        }
        this.number = number;
        LinkedHashMap<RevisionKey<?>, Object> copy =
                new LinkedHashMap<RevisionKey<?>, Object>(
                        Objects.requireNonNull(values, "values"));
        for (Map.Entry<RevisionKey<?>, Object> entry : copy.entrySet()) {
            RevisionKey<?> key = Objects.requireNonNull(entry.getKey(), "key");
            Object value = Objects.requireNonNull(entry.getValue(), "value");
            if (!key.type().isInstance(value)) {
                throw new IllegalArgumentException(
                        "value for " + key.id() + " must be " + key.type().getName());
            }
        }
        this.values = Collections.unmodifiableMap(copy);
    }

    public static RuntimeRevision empty() {
        return EMPTY;
    }

    public static RuntimeRevision of(long number, Map<RevisionKey<?>, ?> values) {
        return new RuntimeRevision(number, values);
    }

    public long number() {
        return number;
    }

    public <T> Optional<T> find(RevisionKey<T> key) {
        Objects.requireNonNull(key, "key");
        Object value = values.get(key);
        return value == null ? Optional.<T>empty() : Optional.of(key.type().cast(value));
    }

    public <T> T value(RevisionKey<T> key) {
        Optional<T> value = find(key);
        if (!value.isPresent()) {
            throw new NoSuchElementException("No value for revision key " + key.id());
        }
        return value.get();
    }

    public Map<RevisionKey<?>, Object> values() {
        return values;
    }
}
