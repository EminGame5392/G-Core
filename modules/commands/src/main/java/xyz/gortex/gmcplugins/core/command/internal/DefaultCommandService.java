// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.command.internal;

import java.util.Objects;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executor;
import xyz.gortex.gmcplugins.core.command.CommandDefinition;
import xyz.gortex.gmcplugins.core.command.CommandInvocation;
import xyz.gortex.gmcplugins.core.command.CommandRegistration;
import xyz.gortex.gmcplugins.core.command.CommandResult;
import xyz.gortex.gmcplugins.core.command.CommandService;
import xyz.gortex.gmcplugins.core.command.SuggestionResult;
import xyz.gortex.gmcplugins.core.command.internal.tree.ImmutableCommandTree;
import xyz.gortex.gmcplugins.core.localization.LocalizationService;
import xyz.gortex.gmcplugins.core.permission.PermissionService;

/** Platform-neutral command service backed by revisioned immutable trees. */
public final class DefaultCommandService implements CommandService {
    private final ImmutableCommandTree tree = new ImmutableCommandTree();
    private final CommandExecutor commandExecutor;
    private final SuggestionExecutor suggestionExecutor;
    private final CommandHelpRenderer helpRenderer;

    public DefaultCommandService(PermissionService permissions, LocalizationService localization,
            Executor executor, SuggestionExecutor.TimeoutScheduler timeouts) {
        this(permissions, localization, executor, executor, timeouts);
    }

    /**
     * Creates a service whose handlers and suggestion providers run on different executors.
     * Platform adapters use it to keep handlers on the server thread while bounded
     * suggestions never wait for that thread.
     */
    public DefaultCommandService(PermissionService permissions, LocalizationService localization,
            Executor handlerExecutor, Executor suggestionExecutor,
            SuggestionExecutor.TimeoutScheduler timeouts) {
        Objects.requireNonNull(permissions, "permissions");
        this.commandExecutor = new CommandExecutor(permissions, handlerExecutor);
        this.suggestionExecutor = new SuggestionExecutor(
                permissions, suggestionExecutor, timeouts, () -> tree.snapshot().revision());
        this.helpRenderer = new CommandHelpRenderer(permissions, localization);
    }

    @Override
    public CommandRegistration register(CommandDefinition definition) {
        return tree.register(definition);
    }

    @Override
    public CompletionStage<CommandResult> execute(CommandInvocation invocation) {
        return commandExecutor.execute(tree.snapshot(), Objects.requireNonNull(invocation, "invocation"));
    }

    @Override
    public CompletionStage<SuggestionResult> suggest(CommandInvocation invocation) {
        return suggestionExecutor.suggest(tree.snapshot(), Objects.requireNonNull(invocation, "invocation"));
    }

    public CommandHelpRenderer helpRenderer() {
        return helpRenderer;
    }

    ImmutableCommandTree tree() {
        return tree;
    }
}
