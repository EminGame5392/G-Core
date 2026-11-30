// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.paper.internal.command;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.BiConsumer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginIdentifiableCommand;
import org.bukkit.plugin.Plugin;
import xyz.gortex.gmcplugins.core.command.CommandDefinition;
import xyz.gortex.gmcplugins.core.command.CommandInvocation;
import xyz.gortex.gmcplugins.core.command.CommandResult;
import xyz.gortex.gmcplugins.core.command.CommandService;
import xyz.gortex.gmcplugins.core.command.SuggestionResult;
import xyz.gortex.gmcplugins.core.paper.internal.text.PaperMessenger;

/** Bukkit command that forwards to the G-Core command service. */
public final class BridgedCommand extends Command implements PluginIdentifiableCommand {
    private final Plugin plugin;
    private final CommandDefinition definition;
    private final CommandService service;
    private final PaperMessenger messenger;
    private final Executor mainThread;
    private final BiConsumer<String, Throwable> failures;

    public BridgedCommand(Plugin plugin, CommandDefinition definition, CommandService service,
            PaperMessenger messenger, Executor mainThread, BiConsumer<String, Throwable> failures) {
        super(definition.name(), "", "/" + definition.name(),
                new ArrayList<String>(definition.aliases()));
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.definition = definition;
        this.service = Objects.requireNonNull(service, "service");
        this.messenger = Objects.requireNonNull(messenger, "messenger");
        this.mainThread = Objects.requireNonNull(mainThread, "mainThread");
        this.failures = Objects.requireNonNull(failures, "failures");
        setPermission(definition.root().permission().orElse(null));
    }

    @Override
    public boolean execute(CommandSender sender, String label, String[] args) {
        CommandInvocation invocation = CommandInvocation.of(Senders.subject(sender),
                definition.name(), CommandInput.executionTokens(args), Senders.locale(sender));
        CompletableFuture<CommandResult> result;
        try {
            result = service.execute(invocation).toCompletableFuture();
        } catch (RuntimeException failure) {
            failures.accept("G-Core command dispatch failed: " + definition.name(), failure);
            return true;
        }
        result.whenComplete((value, failure) -> mainThread.execute(() -> {
            if (failure != null) {
                failures.accept("G-Core command failed: " + definition.name(), failure);
            } else if (value != null) {
                messenger.sendResult(sender, value);
            }
        }));
        return true;
    }

    /**
     * Synchronous fallback used when the asynchronous Paper event did not answer. It never
     * waits on the server thread: only an already completed suggestion is returned.
     */
    @Override
    public List<String> tabComplete(CommandSender sender, String alias, String[] args) {
        CompletableFuture<SuggestionResult> pending = suggest(sender, args);
        if (pending.isDone() && !pending.isCompletedExceptionally()) {
            return new ArrayList<String>(pending.join().suggestions());
        }
        return Collections.emptyList();
    }

    CompletableFuture<SuggestionResult> suggest(CommandSender sender, String[] args) {
        try {
            return service.suggest(CommandInvocation.of(Senders.subject(sender), definition.name(),
                    CommandInput.suggestionTokens(args), Senders.locale(sender))).toCompletableFuture();
        } catch (RuntimeException failure) {
            CompletableFuture<SuggestionResult> failed = new CompletableFuture<SuggestionResult>();
            failed.completeExceptionally(failure);
            return failed;
        }
    }

    public CommandDefinition definition() {
        return definition;
    }

    @Override
    public Plugin getPlugin() {
        return plugin;
    }
}
