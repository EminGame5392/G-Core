// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.command;

import java.util.concurrent.CompletionStage;

/** Produces bounded command suggestions. */
public interface SuggestionProvider {
    CompletionStage<SuggestionResult> suggest(
            CommandInvocation invocation, ParsedArguments arguments, String remainingInput);
}
