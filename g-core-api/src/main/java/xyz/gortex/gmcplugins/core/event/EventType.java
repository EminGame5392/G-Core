// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.event;

import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Stable key of a local event. Two types are equal when namespace, id and Java type match.
 *
 * @param <E> immutable event class
 */
public final class EventType<E> {
    /** Namespace pattern, usually the plugin id. */
    public static final String NAMESPACE_PATTERN = "[a-z][a-z0-9_-]{0,31}";
    /** Event id pattern inside the namespace. */
    public static final String ID_PATTERN = "[a-z][a-z0-9_.-]{0,63}";

    private static final Pattern NAMESPACE = Pattern.compile(NAMESPACE_PATTERN);
    private static final Pattern ID = Pattern.compile(ID_PATTERN);

    private final String namespace;
    private final String id;
    private final Class<E> type;

    private EventType(String namespace, String id, Class<E> type) {
        this.namespace = require(NAMESPACE, namespace, "namespace");
        this.id = require(ID, id, "id");
        this.type = Objects.requireNonNull(type, "type");
    }

    public static <E> EventType<E> of(String namespace, String id, Class<E> type) {
        return new EventType<E>(namespace, id, type);
    }

    public String namespace() {
        return namespace;
    }

    public String id() {
        return id;
    }

    public Class<E> type() {
        return type;
    }

    /** @return {@code namespace:id} */
    public String key() {
        return namespace + ':' + id;
    }

    static String require(Pattern pattern, String value, String field) {
        Objects.requireNonNull(value, field);
        if (!pattern.matcher(value).matches()) {
            throw new IllegalArgumentException(field + " is invalid: " + value);
        }
        return value;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof EventType)) {
            return false;
        }
        EventType<?> that = (EventType<?>) other;
        return namespace.equals(that.namespace) && id.equals(that.id) && type.equals(that.type);
    }

    @Override
    public int hashCode() {
        return Objects.hash(namespace, id, type);
    }

    @Override
    public String toString() {
        return "EventType{" + key() + ", " + type.getName() + '}';
    }
}
