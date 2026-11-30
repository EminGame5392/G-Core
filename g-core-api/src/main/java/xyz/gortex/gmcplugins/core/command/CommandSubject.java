// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.command;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/** Platform-neutral identity of a command sender. */
public final class CommandSubject {
    private final CommandSubjectType type;
    private final String name;
    private final UUID uniqueId;

    private CommandSubject(CommandSubjectType type, String name, UUID uniqueId) {
        this.type = Objects.requireNonNull(type, "type");
        this.name = requireName(name);
        this.uniqueId = uniqueId;
    }

    public static CommandSubject of(CommandSubjectType type, String name, UUID uniqueId) {
        return new CommandSubject(type, name, uniqueId);
    }

    public CommandSubjectType type() {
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
