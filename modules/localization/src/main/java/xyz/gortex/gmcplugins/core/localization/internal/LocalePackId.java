// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.localization.internal;

import java.util.Objects;
import java.util.regex.Pattern;

/** Stable namespace and locale identity of one message pack. */
public final class LocalePackId implements Comparable<LocalePackId> {
    private static final Pattern NAMESPACE = Pattern.compile("[a-z0-9][a-z0-9._-]{0,63}");
    private static final Pattern LOCALE = Pattern.compile("[a-z]{2}_[A-Z]{2}");

    private final String namespace;
    private final String locale;

    private LocalePackId(String namespace, String locale) {
        this.namespace = require(namespace, NAMESPACE, "namespace");
        this.locale = require(locale, LOCALE, "locale");
    }

    public static LocalePackId of(String namespace, String locale) {
        return new LocalePackId(namespace, locale);
    }

    public String namespace() {
        return namespace;
    }

    public String locale() {
        return locale;
    }

    @Override
    public int compareTo(LocalePackId other) {
        int namespaceOrder = namespace.compareTo(Objects.requireNonNull(other, "other").namespace);
        return namespaceOrder != 0 ? namespaceOrder : locale.compareTo(other.locale);
    }

    @Override
    public boolean equals(Object other) {
        return this == other
                || (other instanceof LocalePackId
                        && namespace.equals(((LocalePackId) other).namespace)
                        && locale.equals(((LocalePackId) other).locale));
    }

    @Override
    public int hashCode() {
        return Objects.hash(namespace, locale);
    }

    @Override
    public String toString() {
        return namespace + '/' + locale;
    }

    private static String require(String value, Pattern pattern, String field) {
        Objects.requireNonNull(value, field);
        if (!pattern.matcher(value).matches()) {
            throw new IllegalArgumentException(field + " must match " + pattern.pattern());
        }
        return value;
    }
}
