// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.command.internal.argument;

import java.util.Objects;

public final class ParsedValue<T> {
    private final T value;
    private final int consumedTokens;

    private ParsedValue(T value, int consumedTokens) {
        this.value = Objects.requireNonNull(value, "value");
        if (consumedTokens < 1) throw new IllegalArgumentException("consumedTokens must be positive");
        this.consumedTokens = consumedTokens;
    }

    public static <T> ParsedValue<T> of(T value, int consumedTokens) {
        return new ParsedValue<T>(value, consumedTokens);
    }

    public T value() { return value; }
    public int consumedTokens() { return consumedTokens; }
}
