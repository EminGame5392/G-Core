// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.localization;

import java.util.Objects;
import java.util.regex.Pattern;

/** Stable namespaced localization key. */
public final class MessageKey {
    private static final Pattern IDENTITY = Pattern.compile("[a-z0-9][a-z0-9._-]{0,63}");

    private final String namespace;
    private final String value;

    private MessageKey(String namespace, String value) {
        this.namespace = requireIdentity(namespace, "namespace");
        this.value = requireIdentity(value, "value");
    }

    public static MessageKey of(String namespace, String value) {
        return new MessageKey(namespace, value);
    }

    public String namespace() {
        return namespace;
    }

    public String value() {
        return value;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof MessageKey)) {
            return false;
        }
        MessageKey that = (MessageKey) other;
        return namespace.equals(that.namespace) && value.equals(that.value);
    }

    @Override
    public int hashCode() {
        return Objects.hash(namespace, value);
    }

    @Override
    public String toString() {
        return namespace + ':' + value;
    }

    private static String requireIdentity(String value, String field) {
        Objects.requireNonNull(value, field);
        if (!IDENTITY.matcher(value).matches()) {
            throw new IllegalArgumentException(field + " must match " + IDENTITY.pattern());
        }
        return value;
    }
}
