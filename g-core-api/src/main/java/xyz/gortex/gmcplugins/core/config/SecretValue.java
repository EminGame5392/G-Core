// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.config;

import java.util.Arrays;
import java.util.Objects;

/** Redacted wrapper for resolved secret characters. */
public final class SecretValue {
    private final char[] value;

    private SecretValue(char[] value) {
        this.value = Arrays.copyOf(Objects.requireNonNull(value, "value"), value.length);
    }

    public static SecretValue of(char[] value) {
        return new SecretValue(value);
    }

    public char[] reveal() {
        return Arrays.copyOf(value, value.length);
    }

    @Override
    public String toString() {
        return "<redacted>";
    }
}
