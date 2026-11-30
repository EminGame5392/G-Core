// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.permission;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;

/** Immutable string contexts attached to one permission request. */
public final class PermissionContexts {
    private static final Pattern KEY = Pattern.compile("[a-z][a-z0-9._-]{0,63}");
    private static final PermissionContexts EMPTY =
            new PermissionContexts(Collections.<String, String>emptyMap());

    private final Map<String, String> values;

    private PermissionContexts(Map<String, String> values) {
        LinkedHashMap<String, String> copy =
                new LinkedHashMap<String, String>(Objects.requireNonNull(values, "values"));
        for (Map.Entry<String, String> entry : copy.entrySet()) {
            if (!KEY.matcher(entry.getKey()).matches()) {
                throw new IllegalArgumentException("context key must match " + KEY.pattern());
            }
            String value = Objects.requireNonNull(entry.getValue(), "context value");
            if (value.trim().isEmpty()) {
                throw new IllegalArgumentException("context value must not be blank");
            }
        }
        this.values = Collections.unmodifiableMap(copy);
    }

    public static PermissionContexts empty() {
        return EMPTY;
    }

    public static PermissionContexts of(Map<String, String> values) {
        return new PermissionContexts(values);
    }

    public Optional<String> get(String key) {
        return Optional.ofNullable(values.get(Objects.requireNonNull(key, "key")));
    }

    public Map<String, String> asMap() {
        return values;
    }
}
