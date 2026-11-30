// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.gui;

import java.util.concurrent.CompletionStage;

/** Asynchronous response to a cancelled native drag. */
@FunctionalInterface
public interface GuiDragHandler {
    CompletionStage<GuiUpdate> handle(GuiDrag drag);
}
