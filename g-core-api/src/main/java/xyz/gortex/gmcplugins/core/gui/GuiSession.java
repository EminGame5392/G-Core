// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.gui;

import java.util.UUID;
import java.util.concurrent.CompletionStage;

/** Live GUI session controlled through revision-checked operations. */
public interface GuiSession {
    UUID id();
    GuiSubject subject();
    GuiScreen screen();
    long revision();
    boolean open();
    CompletionStage<GuiResult> update(long expectedRevision, GuiScreen replacement);
    CompletionStage<GuiResult> close();
}
