// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.command.internal;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executor;
import xyz.gortex.gmcplugins.core.command.ArgumentType;
import xyz.gortex.gmcplugins.core.command.CommandDefinition;
import xyz.gortex.gmcplugins.core.command.CommandHandler;
import xyz.gortex.gmcplugins.core.command.CommandInvocation;
import xyz.gortex.gmcplugins.core.command.CommandNode;
import xyz.gortex.gmcplugins.core.command.CommandResult;
import xyz.gortex.gmcplugins.core.command.CommandSubject;
import xyz.gortex.gmcplugins.core.command.CommandSubjectType;
import xyz.gortex.gmcplugins.core.command.ParsedArguments;
import xyz.gortex.gmcplugins.core.command.internal.argument.CommandParser;
import xyz.gortex.gmcplugins.core.command.internal.argument.ParsedValue;
import xyz.gortex.gmcplugins.core.command.internal.tree.ImmutableCommandTree;
import xyz.gortex.gmcplugins.core.permission.PermissionContexts;
import xyz.gortex.gmcplugins.core.permission.PermissionRequest;
import xyz.gortex.gmcplugins.core.permission.PermissionService;
import xyz.gortex.gmcplugins.core.permission.PermissionSubject;
import xyz.gortex.gmcplugins.core.permission.PermissionSubjectType;
import xyz.gortex.gmcplugins.core.result.GCoreProblem;
import xyz.gortex.gmcplugins.core.result.GCoreResult;

/** Parses, authorizes and invokes one command against a captured tree revision. */
public final class CommandExecutor {
    private final PermissionService permissions;
    private final Executor executor;
    private final CommandParser parser = new CommandParser();

    public CommandExecutor(PermissionService permissions, Executor executor) {
        this.permissions = java.util.Objects.requireNonNull(permissions, "permissions");
        this.executor = java.util.Objects.requireNonNull(executor, "executor");
    }

    public CompletionStage<CommandResult> execute(
            ImmutableCommandTree.Snapshot snapshot, CommandInvocation invocation) {
        CommandDefinition definition = snapshot.commands().get(invocation.command());
        if (definition == null) return completed(problem("COMMAND_UNAVAILABLE", false));
        ParseOutcome outcome;
        try {
            outcome = parse(definition.root(), invocation);
        } catch (RuntimeException error) {
            return completed(problem("INTERNAL_ERROR", true));
        }
        if (outcome.problem != null) return completed(CommandResult.failure(outcome.problem));
        CommandHandler handler = outcome.node.handler().orElse(null);
        if (handler == null) return completed(problem("COMMAND_INVALID_USAGE", false));

        CompletableFuture<CommandResult> result = new CompletableFuture<CommandResult>();
        try {
            executor.execute(() -> invoke(handler, invocation, outcome.arguments, result));
        } catch (RuntimeException error) {
            result.complete(problem("INTERNAL_ERROR", true));
        }
        return result;
    }

    private ParseOutcome parse(CommandNode root, CommandInvocation invocation) {
        CommandNode current = root;
        Map<String, Object> arguments = new LinkedHashMap<String, Object>();
        GCoreProblem denied = permissionProblem(current, invocation.subject());
        if (denied != null) return ParseOutcome.failure(denied);
        int index = 0;
        while (index < invocation.input().size()) {
            String token = invocation.input().get(index);
            CommandNode next = literal(current, token).orElse(null);
            if (next != null) {
                index++;
            } else {
                next = argument(current).orElse(null);
                if (next == null) return ParseOutcome.failure(problemValue("COMMAND_INVALID_USAGE", false));
                GCoreResult<? extends ParsedValue<?>> parsed = parseArgument(
                        next.argumentType().get(), invocation, index);
                if (!parsed.isSuccess()) return ParseOutcome.failure(parsed.problem().get());
                ParsedValue<?> value = parsed.value().get();
                arguments.put(next.name(), value.value());
                index += value.consumedTokens();
            }
            current = next;
            denied = permissionProblem(current, invocation.subject());
            if (denied != null) return ParseOutcome.failure(denied);
        }
        return ParseOutcome.success(current, ParsedArguments.of(arguments));
    }

    private void invoke(CommandHandler handler, CommandInvocation invocation,
            ParsedArguments arguments, CompletableFuture<CommandResult> target) {
        CompletionStage<CommandResult> stage;
        try {
            stage = java.util.Objects.requireNonNull(
                    handler.execute(invocation, arguments), "handler stage");
        } catch (RuntimeException error) {
            target.complete(problem("INTERNAL_ERROR", true));
            return;
        }
        stage.whenComplete((value, error) -> {
            if (error != null || value == null) target.complete(problem("INTERNAL_ERROR", true));
            else target.complete(value);
        });
    }

    private GCoreProblem permissionProblem(CommandNode node, CommandSubject subject) {
        String permission = node.permission().orElse(null);
        if (permission == null) return null;
        PermissionRequest request = PermissionRequest.of(toPermissionSubject(subject), permission,
                PermissionContexts.empty());
        return permissions.isAllowed(request)
                ? null
                : problemValue("COMMAND_PERMISSION_DENIED", false);
    }

    static Optional<CommandNode> literal(CommandNode node, String name) {
        return node.children().stream()
                .filter(child -> !child.argumentType().isPresent() && child.name().equals(name))
                .findFirst();
    }

    static Optional<CommandNode> argument(CommandNode node) {
        return node.children().stream().filter(child -> child.argumentType().isPresent()).findFirst();
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private GCoreResult<? extends ParsedValue<?>> parseArgument(
            ArgumentType<?> type, CommandInvocation invocation, int index) {
        return parser.parse((ArgumentType) type, invocation.input(), index);
    }

    static PermissionSubject toPermissionSubject(CommandSubject subject) {
        PermissionSubjectType type = subject.type() == CommandSubjectType.PLAYER
                ? PermissionSubjectType.PLAYER
                : subject.type() == CommandSubjectType.CONSOLE
                        ? PermissionSubjectType.CONSOLE
                        : PermissionSubjectType.OTHER;
        return PermissionSubject.of(type, subject.name(), subject.uniqueId().orElse(null));
    }

    static CommandResult problem(String code, boolean correlation) {
        return CommandResult.failure(problemValue(code, correlation));
    }

    static GCoreProblem problemValue(String code, boolean correlation) {
        String messageCode = code.startsWith("COMMAND_") ? code.substring(8) : code;
        GCoreProblem problem = GCoreProblem.of(code, "gcore.error.command."
                + messageCode.toLowerCase(java.util.Locale.ROOT).replace('_', '-'));
        return correlation ? problem.withCorrelationId(UUID.randomUUID().toString()) : problem;
    }

    private static CompletionStage<CommandResult> completed(CommandResult result) {
        return CompletableFuture.completedFuture(result);
    }

    private static final class ParseOutcome {
        private final CommandNode node;
        private final ParsedArguments arguments;
        private final GCoreProblem problem;

        private ParseOutcome(CommandNode node, ParsedArguments arguments, GCoreProblem problem) {
            this.node = node;
            this.arguments = arguments;
            this.problem = problem;
        }
        private static ParseOutcome success(CommandNode node, ParsedArguments arguments) {
            return new ParseOutcome(node, arguments, null);
        }
        private static ParseOutcome failure(GCoreProblem problem) {
            return new ParseOutcome(null, null, problem);
        }
    }
}
