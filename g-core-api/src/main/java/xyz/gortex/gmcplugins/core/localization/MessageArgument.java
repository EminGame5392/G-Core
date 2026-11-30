// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.localization;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.Objects;

/** Typed, untrusted localization argument. */
public class MessageArgument {
    public enum Type {
        PLAIN_TEXT,
        NUMBER,
        BOOLEAN,
        DURATION,
        IDENTIFIER,
        EXTENSION
    }

    private final Type type;
    private final Object value;

    protected MessageArgument(Type type, Object value) {
        this.type = Objects.requireNonNull(type, "type");
        this.value = Objects.requireNonNull(value, "value");
    }

    public static MessageArgument plainText(String value) {
        return new MessageArgument(Type.PLAIN_TEXT, value);
    }

    public static MessageArgument number(BigDecimal value) {
        return new MessageArgument(Type.NUMBER, value);
    }

    public static MessageArgument bool(boolean value) {
        return new MessageArgument(Type.BOOLEAN, Boolean.valueOf(value));
    }

    public static MessageArgument duration(Duration value) {
        return new MessageArgument(Type.DURATION, value);
    }

    public static MessageArgument identifier(String value) {
        Objects.requireNonNull(value, "value");
        if (!value.matches(
                "[a-z0-9][a-z0-9._-]{0,63}:[a-z0-9][a-z0-9._/-]{0,127}")) {
            throw new IllegalArgumentException("value is not a namespaced identifier");
        }
        return new MessageArgument(Type.IDENTIFIER, value);
    }

    public Type type() {
        return type;
    }

    public Object value() {
        return value;
    }
}
