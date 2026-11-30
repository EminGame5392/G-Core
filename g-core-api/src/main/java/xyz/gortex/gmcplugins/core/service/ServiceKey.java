// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.service;

import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Identifies a service by namespace, name, and exposed type.
 *
 * @param <T> exposed service type
 */
public final class ServiceKey<T> {
    private static final Pattern IDENTITY_PART =
            Pattern.compile("[a-z0-9][a-z0-9._-]{0,63}");

    private final String namespace;
    private final String name;
    private final Class<T> type;

    private ServiceKey(String namespace, String name, Class<T> type) {
        this.namespace = requireIdentityPart(namespace, "namespace");
        this.name = requireIdentityPart(name, "name");
        this.type = Objects.requireNonNull(type, "type");
    }

    /**
     * Creates a service key.
     *
     * @param namespace owner namespace
     * @param name service name
     * @param type exposed service type
     * @param <T> exposed service type
     * @return a new service key
     * @throws NullPointerException if any argument is {@code null}
     * @throws IllegalArgumentException if the namespace or name is not a stable identifier
     */
    public static <T> ServiceKey<T> of(String namespace, String name, Class<T> type) {
        return new ServiceKey<T>(namespace, name, type);
    }

    /**
     * Returns the owner namespace.
     *
     * @return namespace
     */
    public String namespace() {
        return namespace;
    }

    /**
     * Returns the service name.
     *
     * @return name
     */
    public String name() {
        return name;
    }

    /**
     * Returns the exposed service type.
     *
     * @return exposed type
     */
    public Class<T> type() {
        return type;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof ServiceKey)) {
            return false;
        }
        ServiceKey<?> that = (ServiceKey<?>) other;
        return namespace.equals(that.namespace) && name.equals(that.name) && type.equals(that.type);
    }

    @Override
    public int hashCode() {
        return Objects.hash(namespace, name, type);
    }

    @Override
    public String toString() {
        return namespace + ':' + name + '<' + type.getName() + '>';
    }

    private static String requireIdentityPart(String value, String field) {
        Objects.requireNonNull(value, field);
        if (!IDENTITY_PART.matcher(value).matches()) {
            throw new IllegalArgumentException(
                    field + " must match " + IDENTITY_PART.pattern() + ": " + value);
        }
        return value;
    }
}
