// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.runtime.reload;

import java.util.Objects;
import java.util.regex.Pattern;

/** Typed identity of one value stored in a runtime revision. */
public final class RevisionKey<T> {
    private static final Pattern IDENTITY = Pattern.compile("[a-z0-9][a-z0-9._-]{0,63}");

    private final String id;
    private final Class<T> type;

    private RevisionKey(String id, Class<T> type) {
        this.id = requireIdentity(id);
        this.type = Objects.requireNonNull(type, "type");
    }

    public static <T> RevisionKey<T> of(String id, Class<T> type) {
        return new RevisionKey<T>(id, type);
    }

    public String id() {
        return id;
    }

    public Class<T> type() {
        return type;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof RevisionKey)) {
            return false;
        }
        RevisionKey<?> that = (RevisionKey<?>) other;
        return id.equals(that.id) && type.equals(that.type);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id, type);
    }

    @Override
    public String toString() {
        return id + '<' + type.getName() + '>';
    }

    private static String requireIdentity(String value) {
        Objects.requireNonNull(value, "id");
        if (!IDENTITY.matcher(value).matches()) {
            throw new IllegalArgumentException("id must match " + IDENTITY.pattern());
        }
        return value;
    }
}
