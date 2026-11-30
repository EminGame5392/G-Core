// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.gui;

import java.util.Objects;
import java.util.UUID;

/** Immutable player identity owning a GUI session. */
public final class GuiSubject {
    private final UUID playerId;
    private final String name;

    private GuiSubject(UUID playerId, String name) {
        this.playerId = Objects.requireNonNull(playerId, "playerId");
        this.name = requireName(name);
    }

    public static GuiSubject of(UUID playerId, String name) {
        return new GuiSubject(playerId, name);
    }

    public UUID playerId() { return playerId; }
    public String name() { return name; }

    private static String requireName(String value) {
        String checked = Objects.requireNonNull(value, "name").trim();
        if (checked.isEmpty()) throw new IllegalArgumentException("name must not be blank");
        return checked;
    }
}
