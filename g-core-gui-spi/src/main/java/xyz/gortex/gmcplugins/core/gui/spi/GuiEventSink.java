// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.gui.spi;

/** Normalized event destination owned by the GUI runtime. */
public interface GuiEventSink {
    void click(GuiPlatformClick event);
    void drag(GuiPlatformDrag event);
    void close(GuiPlatformClose event);
}
