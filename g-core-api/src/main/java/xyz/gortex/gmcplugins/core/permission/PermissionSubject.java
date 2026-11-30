// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.permission;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/** Platform-neutral identity used for a permission check. */
public final class PermissionSubject {
    private final PermissionSubjectType type;
    private final String name;
    private final UUID uniqueId;

    private PermissionSubject(PermissionSubjectType type, String name, UUID uniqueId) {
        this.type = Objects.requireNonNull(type, "type");
        this.name = requireName(name);
        this.uniqueId = uniqueId;
    }

    public static PermissionSubject of(
            PermissionSubjectType type, String name, UUID uniqueId) {
        return new PermissionSubject(type, name, uniqueId);
    }

    public PermissionSubjectType type() {
        return type;
    }

    public String name() {
        return name;
    }

    public Optional<UUID> uniqueId() {
        return Optional.ofNullable(uniqueId);
    }

    private static String requireName(String value) {
        Objects.requireNonNull(value, "name");
        if (value.trim().isEmpty()) {
            throw new IllegalArgumentException("name must not be blank");
        }
        return value;
    }
}
