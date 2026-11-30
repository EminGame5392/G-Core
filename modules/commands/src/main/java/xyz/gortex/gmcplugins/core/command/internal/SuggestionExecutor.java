// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.command.internal;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executor;
import java.util.function.LongSupplier;
import xyz.gortex.gmcplugins.core.command.ArgumentType;
import xyz.gortex.gmcplugins.core.command.CommandDefinition;
import xyz.gortex.gmcplugins.core.command.CommandInvocation;
import xyz.gortex.gmcplugins.core.command.CommandNode;
import xyz.gortex.gmcplugins.core.command.ParsedArguments;
import xyz.gortex.gmcplugins.core.command.SuggestionProvider;
import xyz.gortex.gmcplugins.core.command.SuggestionResult;
import xyz.gortex.gmcplugins.core.command.internal.argument.CommandParser;
import xyz.gortex.gmcplugins.core.command.internal.argument.ParsedValue;
import xyz.gortex.gmcplugins.core.command.internal.tree.ImmutableCommandTree;
import xyz.gortex.gmcplugins.core.permission.PermissionContexts;
import xyz.gortex.gmcplugins.core.permission.PermissionRequest;
import xyz.gortex.gmcplugins.core.permission.PermissionService;
import xyz.gortex.gmcplugins.core.result.GCoreResult;

/** Applies revision, deadline and result-count bounds to command suggestions. */
public final class SuggestionExecutor {
    public interface TimeoutScheduler {
        AutoCloseable schedule(Runnable action, long delayMillis);
    }

    private static final int MAX_RESULTS = 100;
    private static final long MAX_DEADLINE_MILLIS = 150L;
    private final PermissionService permissions;
    private final Executor executor;
    private final TimeoutScheduler timeouts;
    private final LongSupplier activeRevision;
    private final CommandParser parser = new CommandParser();

    public SuggestionExecutor(PermissionService permissions, Executor executor,
            TimeoutScheduler timeouts, LongSupplier activeRevision) {
        this.permissions = java.util.Objects.requireNonNull(permissions, "permissions");
        this.executor = java.util.Objects.requireNonNull(executor, "executor");
        this.timeouts = java.util.Objects.requireNonNull(timeouts, "timeouts");
        this.activeRevision = java.util.Objects.requireNonNull(activeRevision, "activeRevision");
    }

    public CompletionStage<SuggestionResult> suggest(
            ImmutableCommandTree.Snapshot snapshot, CommandInvocation invocation) {
        CommandDefinition definition = snapshot.commands().get(invocation.command());
        if (definition == null) return completed(Collections.<String>emptyList());
        SuggestionTarget target = target(definition.root(), invocation);
        if (target == null) return completed(Collections.<String>emptyList());
        List<String> literals = literals(target.node, target.remaining, invocation);
        CommandNode argument = CommandExecutor.argument(target.node)
                .filter(node -> visible(node, invocation))
                .orElse(null);
        SuggestionProvider provider = argument == null
                ? null
                : argument.suggestionProvider().orElse(null);
        if (provider == null) return completed(literals);

        CompletableFuture<SuggestionResult> result = new CompletableFuture<SuggestionResult>();
        AutoCloseable timeout = timeouts.schedule(
                () -> result.complete(SuggestionResult.of(Collections.<String>emptyList())),
                MAX_DEADLINE_MILLIS);
        try {
            executor.execute(() -> invokeProvider(
                    provider, invocation, target, snapshot, timeout, result));
        } catch (RuntimeException error) {
            close(timeout);
            return CompletableFuture.completedFuture(SuggestionResult.failure(
                    CommandExecutor.problemValue("INTERNAL_ERROR", true)));
        }
        return result;
    }

    private void invokeProvider(SuggestionProvider provider, CommandInvocation invocation,
            SuggestionTarget target, ImmutableCommandTree.Snapshot snapshot,
            AutoCloseable timeout, CompletableFuture<SuggestionResult> result) {
        CompletionStage<SuggestionResult> stage;
        try {
            stage = java.util.Objects.requireNonNull(provider.suggest(
                    invocation, ParsedArguments.of(target.arguments), target.remaining),
                    "suggestion stage");
        } catch (RuntimeException error) {
            close(timeout);
            result.complete(SuggestionResult.failure(
                    CommandExecutor.problemValue("INTERNAL_ERROR", true)));
            return;
        }
        stage.whenComplete((value, error) -> {
            close(timeout);
            if (result.isDone()) return;
            if (error != null || value == null) {
                result.complete(SuggestionResult.failure(
                        CommandExecutor.problemValue("INTERNAL_ERROR", true)));
            } else if (activeRevision.getAsLong() != snapshot.revision()) {
                result.complete(SuggestionResult.of(Collections.<String>emptyList()));
            } else if (!value.isSuccess()) {
                result.complete(value);
            } else {
                result.complete(SuggestionResult.of(limit(value.suggestions())));
            }
        });
    }

    private SuggestionTarget target(CommandNode root, CommandInvocation invocation) {
        if (!visible(root, invocation)) return null;
        List<String> tokens = invocation.input();
        CommandNode current = root;
        Map<String, Object> arguments = new LinkedHashMap<String, Object>();
        int complete = Math.max(0, tokens.size() - 1);
        List<String> completedTokens = tokens.subList(0, complete);
        int index = 0;
        while (index < complete) {
            String token = tokens.get(index);
            CommandNode literal = CommandExecutor.literal(current, token).orElse(null);
            if (literal != null) {
                if (!visible(literal, invocation)) return null;
                current = literal;
                index++;
                continue;
            }
            CommandNode argument = CommandExecutor.argument(current).orElse(null);
            if (argument == null || !visible(argument, invocation)) return null;
            GCoreResult<? extends ParsedValue<?>> parsed =
                    parseArgument(argument.argumentType().get(), completedTokens, index);
            if (!parsed.isSuccess()) return null;
            ParsedValue<?> value = parsed.value().get();
            arguments.put(argument.name(), value.value());
            current = argument;
            index += value.consumedTokens();
        }
        String remaining = tokens.isEmpty() ? "" : tokens.get(tokens.size() - 1);
        return new SuggestionTarget(current, arguments, remaining);
    }

    private List<String> literals(
            CommandNode node, String prefix, CommandInvocation invocation) {
        List<String> values = new ArrayList<String>();
        for (CommandNode child : node.children()) {
            if (!child.argumentType().isPresent()
                    && child.name().startsWith(prefix)
                    && visible(child, invocation)) {
                values.add(child.name());
            }
        }
        Collections.sort(values);
        return limit(values);
    }

    private boolean visible(CommandNode node, CommandInvocation invocation) {
        String permission = node.permission().orElse(null);
        return permission == null || permissions.isAllowed(PermissionRequest.of(
                CommandExecutor.toPermissionSubject(invocation.subject()), permission,
                PermissionContexts.empty()));
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private GCoreResult<? extends ParsedValue<?>> parseArgument(
            ArgumentType<?> type, List<String> tokens, int index) {
        return parser.parse((ArgumentType) type, tokens, index);
    }

    private static List<String> limit(List<String> source) {
        int size = Math.min(MAX_RESULTS, source.size());
        return Collections.unmodifiableList(new ArrayList<String>(source.subList(0, size)));
    }

    private static CompletionStage<SuggestionResult> completed(List<String> values) {
        return CompletableFuture.completedFuture(SuggestionResult.of(values));
    }

    private static void close(AutoCloseable closeable) {
        try {
            closeable.close();
        } catch (Exception ignored) {
            return;
        }
    }

    private static final class SuggestionTarget {
        private final CommandNode node;
        private final Map<String, Object> arguments;
        private final String remaining;

        private SuggestionTarget(CommandNode node, Map<String, Object> arguments, String remaining) {
            this.node = node;
            this.arguments = arguments;
            this.remaining = remaining;
        }
    }
}
