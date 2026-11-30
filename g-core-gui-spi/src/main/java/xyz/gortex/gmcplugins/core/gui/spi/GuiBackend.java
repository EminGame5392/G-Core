// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.gui.spi;

/** Platform boundary that opens a view for its player. */
public interface GuiBackend {
    GuiBackendResult open(GuiView view, GuiEventSink eventSink);
}
