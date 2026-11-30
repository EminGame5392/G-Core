// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.messaging;

import java.util.Objects;
import java.util.regex.Pattern;
import xyz.gortex.gmcplugins.core.event.EventType;

/**
 * Network message type {@code namespace:id@version}. Equality ignores the codec: a server
 * registers one codec per key.
 *
 * @param <T> payload class
 */
public final class MessageType<T> {
    /** Highest supported version number. */
    public static final int MAX_VERSION = 999;

    private static final Pattern NAMESPACE = Pattern.compile(EventType.NAMESPACE_PATTERN);
    private static final Pattern ID = Pattern.compile(EventType.ID_PATTERN);

    private final String namespace;
    private final String id;
    private final int version;
    private final MessageCodec<T> codec;

    private MessageType(String namespace, String id, int version, MessageCodec<T> codec) {
        this.namespace = require(NAMESPACE, namespace, "namespace");
        this.id = require(ID, id, "id");
        if (version < 1 || version > MAX_VERSION) {
            throw new IllegalArgumentException("version must be 1.." + MAX_VERSION);
        }
        this.version = version;
        this.codec = Objects.requireNonNull(codec, "codec");
    }

    public static <T> MessageType<T> of(
            String namespace, String id, int version, MessageCodec<T> codec) {
        return new MessageType<T>(namespace, id, version, codec);
    }

    public String namespace() {
        return namespace;
    }

    public String id() {
        return id;
    }

    public int version() {
        return version;
    }

    public MessageCodec<T> codec() {
        return codec;
    }

    /** @return {@code namespace:id@version} */
    public String key() {
        return namespace + ':' + id + '@' + version;
    }

    private static String require(Pattern pattern, String value, String field) {
        Objects.requireNonNull(value, field);
        if (!pattern.matcher(value).matches()) {
            throw new IllegalArgumentException(field + " is invalid: " + value);
        }
        return value;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof MessageType && key().equals(((MessageType<?>) other).key());
    }

    @Override
    public int hashCode() {
        return key().hashCode();
    }

    @Override
    public String toString() {
        return "MessageType{" + key() + '}';
    }
}
