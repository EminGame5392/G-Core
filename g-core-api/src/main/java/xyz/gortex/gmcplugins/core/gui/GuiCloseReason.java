// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.gui;

/** Stable reason for ending a GUI session. */
public enum GuiCloseReason {
    PLAYER,
    REPLACED,
    SCOPE_CLOSED,
    PLUGIN,
    BACKEND
}
