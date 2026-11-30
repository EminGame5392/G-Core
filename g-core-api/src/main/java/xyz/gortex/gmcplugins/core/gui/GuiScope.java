// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.gui;

import java.util.concurrent.CompletionStage;

/** Plugin-owned GUI session lifetime. */
public interface GuiScope extends AutoCloseable {
    String ownerId();
    CompletionStage<GuiResult> open(GuiSubject subject, GuiScreen screen);
    boolean closed();
    @Override void close();
}
