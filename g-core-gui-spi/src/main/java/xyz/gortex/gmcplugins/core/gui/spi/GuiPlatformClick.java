// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.gui.spi;

import java.util.Objects;
import xyz.gortex.gmcplugins.core.gui.GuiClickType;

/** Cancelled native click normalized by a platform adapter. */
public final class GuiPlatformClick {
    private final long revision;
    private final int slot;
    private final GuiClickType type;

    private GuiPlatformClick(long revision, int slot, GuiClickType type) {
        if (revision < 0L) throw new IllegalArgumentException("revision must not be negative");
        if (slot < 0) throw new IllegalArgumentException("slot must not be negative");
        this.revision = revision;
        this.slot = slot;
        this.type = Objects.requireNonNull(type, "type");
    }

    public static GuiPlatformClick cancelled(long revision, int slot, GuiClickType type) {
        return new GuiPlatformClick(revision, slot, type);
    }

    public long revision() { return revision; }
    public int slot() { return slot; }
    public GuiClickType type() { return type; }
    public boolean nativeOperationCancelled() { return true; }
}
