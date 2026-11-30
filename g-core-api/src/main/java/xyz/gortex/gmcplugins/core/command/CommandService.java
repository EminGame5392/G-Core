// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.command;

import java.util.concurrent.CompletionStage;

/** Registers and executes platform-neutral commands. */
public interface CommandService {
    CommandRegistration register(CommandDefinition definition);

    CompletionStage<CommandResult> execute(CommandInvocation invocation);

    CompletionStage<SuggestionResult> suggest(CommandInvocation invocation);
}
