// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.gui;

import java.util.Objects;
import java.util.Optional;

/** Requested state transition returned by a GUI handler. */
public final class GuiUpdate {
    public enum Type { NO_CHANGE, REPLACE, CLOSE }

    private static final GuiUpdate NO_CHANGE = new GuiUpdate(Type.NO_CHANGE, null);
    private static final GuiUpdate CLOSE = new GuiUpdate(Type.CLOSE, null);

    private final Type type;
    private final GuiScreen screen;

    private GuiUpdate(Type type, GuiScreen screen) {
        this.type = Objects.requireNonNull(type, "type");
        this.screen = screen;
    }

    public static GuiUpdate noChange() { return NO_CHANGE; }
    public static GuiUpdate replace(GuiScreen screen) {
        return new GuiUpdate(Type.REPLACE, Objects.requireNonNull(screen, "screen"));
    }
    public static GuiUpdate close() { return CLOSE; }

    public Type type() { return type; }
    public Optional<GuiScreen> screen() { return Optional.ofNullable(screen); }
}
