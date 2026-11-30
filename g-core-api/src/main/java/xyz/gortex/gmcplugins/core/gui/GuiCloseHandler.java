// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.gui;

/** Notification handler invoked once for a closed session. */
@FunctionalInterface
public interface GuiCloseHandler {
    void handle(GuiCloseEvent event);
}
