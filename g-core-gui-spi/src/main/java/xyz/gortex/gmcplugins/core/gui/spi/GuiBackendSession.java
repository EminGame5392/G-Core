// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.gui.spi;

/** Platform-owned handle for one open inventory view. */
public interface GuiBackendSession {
    GuiBackendResult render(GuiView view);
    GuiBackendResult close();
}
