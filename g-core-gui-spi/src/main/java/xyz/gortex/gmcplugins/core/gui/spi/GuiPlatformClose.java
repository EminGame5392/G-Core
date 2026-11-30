// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.gui.spi;

import java.util.Objects;
import xyz.gortex.gmcplugins.core.gui.GuiCloseReason;

/** Native close notification captured against one rendered revision. */
public final class GuiPlatformClose {
    private final long revision;
    private final GuiCloseReason reason;

    private GuiPlatformClose(long revision, GuiCloseReason reason) {
        if (revision < 0L) throw new IllegalArgumentException("revision must not be negative");
        this.revision = revision;
        this.reason = Objects.requireNonNull(reason, "reason");
    }

    public static GuiPlatformClose of(long revision, GuiCloseReason reason) {
        return new GuiPlatformClose(revision, reason);
    }

    public long revision() { return revision; }
    public GuiCloseReason reason() { return reason; }
}
