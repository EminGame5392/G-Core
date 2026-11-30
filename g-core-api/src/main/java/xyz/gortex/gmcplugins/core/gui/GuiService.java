// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.gui;

/** Creates isolated GUI lifetimes for plugin consumers. */
public interface GuiService {
    GuiScope openScope(String ownerId);
}
