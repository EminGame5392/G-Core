// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.runtime.module;

import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Stable identifier of a runtime module.
 */
public final class ModuleId implements Comparable<ModuleId> {
    private static final Pattern FORMAT = Pattern.compile("[a-z0-9][a-z0-9._-]{0,63}");

    private final String value;

    private ModuleId(String value) {
        this.value = Objects.requireNonNull(value, "value");
        if (!FORMAT.matcher(value).matches()) {
            throw new IllegalArgumentException("Module ID must match " + FORMAT.pattern() + ": " + value);
        }
    }

    /**
     * Creates a module identifier.
     *
     * @param value identifier value
     * @return module identifier
     */
    public static ModuleId of(String value) {
        return new ModuleId(value);
    }

    /**
     * Returns the identifier value.
     *
     * @return identifier value
     */
    public String value() {
        return value;
    }

    @Override
    public int compareTo(ModuleId other) {
        return value.compareTo(Objects.requireNonNull(other, "other").value);
    }

    @Override
    public boolean equals(Object other) {
        return this == other || (other instanceof ModuleId && value.equals(((ModuleId) other).value));
    }

    @Override
    public int hashCode() {
        return value.hashCode();
    }

    @Override
    public String toString() {
        return value;
    }
}
