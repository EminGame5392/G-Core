// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.command;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/** Immutable parsed command arguments. */
public final class ParsedArguments {
    private static final ParsedArguments EMPTY =
            new ParsedArguments(Collections.<String, Object>emptyMap());

    private final Map<String, Object> values;

    private ParsedArguments(Map<String, Object> values) {
        LinkedHashMap<String, Object> copy =
                new LinkedHashMap<String, Object>(Objects.requireNonNull(values, "values"));
        for (Map.Entry<String, Object> entry : copy.entrySet()) {
            requireName(entry.getKey());
            Objects.requireNonNull(entry.getValue(), "argument");
        }
        this.values = Collections.unmodifiableMap(copy);
    }

    public static ParsedArguments empty() {
        return EMPTY;
    }

    public static ParsedArguments of(Map<String, Object> values) {
        return new ParsedArguments(values);
    }

    public Optional<Object> get(String name) {
        return Optional.ofNullable(values.get(Objects.requireNonNull(name, "name")));
    }

    public <T> Optional<T> get(String name, Class<T> type) {
        Objects.requireNonNull(type, "type");
        Object value = values.get(Objects.requireNonNull(name, "name"));
        return value == null || !type.isInstance(value)
                ? Optional.<T>empty()
                : Optional.of(type.cast(value));
    }

    public Map<String, Object> asMap() {
        return values;
    }

    private static void requireName(String value) {
        Objects.requireNonNull(value, "name");
        if (!value.matches("[a-z][a-z0-9_-]{0,63}")) {
            throw new IllegalArgumentException("argument name is invalid");
        }
    }
}
