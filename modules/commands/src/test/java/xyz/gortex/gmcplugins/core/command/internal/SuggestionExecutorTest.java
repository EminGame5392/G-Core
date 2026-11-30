// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.command.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import xyz.gortex.gmcplugins.core.command.CommandDefinition;
import xyz.gortex.gmcplugins.core.command.CommandHandler;
import xyz.gortex.gmcplugins.core.command.CommandNode;
import xyz.gortex.gmcplugins.core.command.CommandRegistration;
import xyz.gortex.gmcplugins.core.command.CommandResult;
import xyz.gortex.gmcplugins.core.command.CommandSubjectType;
import xyz.gortex.gmcplugins.core.command.SuggestionResult;
import xyz.gortex.gmcplugins.core.command.internal.argument.StandardArgumentTypes;
import xyz.gortex.gmcplugins.core.permission.PermissionDecision;
import xyz.gortex.gmcplugins.core.permission.PermissionHealth;
import xyz.gortex.gmcplugins.core.permission.PermissionProvider;
import xyz.gortex.gmcplugins.core.permission.PermissionProviderRegistration;
import xyz.gortex.gmcplugins.core.permission.PermissionRequest;
import xyz.gortex.gmcplugins.core.permission.PermissionService;

class SuggestionExecutorTest {
    @Test
    void completionFromOldTreeRevisionIsDiscarded() {
        ControlledTimeouts timeouts = new ControlledTimeouts();
        DefaultCommandService service = service(timeouts);
        CompletableFuture<SuggestionResult> pending = new CompletableFuture<SuggestionResult>();
        CommandRegistration registration = service.register(command(pending));
        CompletableFuture<SuggestionResult> result = service.suggest(DefaultCommandServiceTest.invocation(
                "alchemy", Collections.singletonList("m"), CommandSubjectType.PLAYER))
                .toCompletableFuture();

        registration.close();
        pending.complete(SuggestionResult.of(java.util.Arrays.asList("mix", "more")));

        assertTrue(result.join().suggestions().isEmpty());
    }

    @Test
    void timeoutAndResultCountAreBoundedWithoutSleeping() {
        ControlledTimeouts timeouts = new ControlledTimeouts();
        DefaultCommandService service = service(timeouts);
        CompletableFuture<SuggestionResult> pending = new CompletableFuture<SuggestionResult>();
        service.register(command(pending));
        CompletableFuture<SuggestionResult> timed = service.suggest(DefaultCommandServiceTest.invocation(
                "alchemy", Collections.singletonList(""), CommandSubjectType.PLAYER))
                .toCompletableFuture();
        assertEquals(150L, timeouts.delayMillis());
        timeouts.fire();
        assertTrue(timed.join().suggestions().isEmpty());

        ControlledTimeouts secondTimeouts = new ControlledTimeouts();
        DefaultCommandService boundedService = service(secondTimeouts);
        CompletableFuture<SuggestionResult> many = new CompletableFuture<SuggestionResult>();
        boundedService.register(command(many));
        CompletableFuture<SuggestionResult> bounded = boundedService.suggest(
                DefaultCommandServiceTest.invocation("alchemy", Collections.singletonList(""),
                        CommandSubjectType.PLAYER)).toCompletableFuture();
        List<String> values = new ArrayList<String>();
        for (int index = 0; index < 120; index++) values.add("value-" + index);
        many.complete(SuggestionResult.of(values));
        assertEquals(100, bounded.join().suggestions().size());
    }

    @Test
    void closedIntermediateBranchHidesSuggestionsAndSkipsProvider() {
        AtomicInteger calls = new AtomicInteger();
        CommandDefinition definition = guardedCommand(calls);
        List<String> input = java.util.Arrays.asList("admin", "");

        DefaultCommandService denied = service(granted());
        denied.register(definition);
        SuggestionResult hidden = denied.suggest(DefaultCommandServiceTest.invocation(
                "alchemy", input, CommandSubjectType.PLAYER)).toCompletableFuture().join();

        assertTrue(hidden.isSuccess());
        assertTrue(hidden.suggestions().isEmpty());
        assertEquals(0, calls.get());

        DefaultCommandService allowed = service(granted("g-test.admin"));
        allowed.register(definition);
        SuggestionResult visible = allowed.suggest(DefaultCommandServiceTest.invocation(
                "alchemy", input, CommandSubjectType.PLAYER)).toCompletableFuture().join();

        assertEquals(Collections.singletonList("reload"), visible.suggestions());
        assertEquals(1, calls.get());
    }

    @Test
    void closedRootHidesLiteralAndArgumentSuggestions() {
        AtomicInteger calls = new AtomicInteger();
        CommandNode argument = DefaultCommandServiceTest.node(
                "action", null, okHandler(), Collections.<CommandNode>emptyList(),
                StandardArgumentTypes.string(), (invocation, arguments, remaining) -> {
                    calls.incrementAndGet();
                    return CompletableFuture.completedFuture(
                            SuggestionResult.of(Collections.singletonList("mix")));
                });
        CommandNode literal = DefaultCommandServiceTest.node(
                "info", null, okHandler(), Collections.<CommandNode>emptyList(), null, null);
        CommandNode root = DefaultCommandServiceTest.node(
                "alchemy", "g-test.root", null, java.util.Arrays.asList(literal, argument),
                null, null);
        DefaultCommandService denied = service(granted());
        denied.register(DefaultCommandServiceTest.definition("alchemy", root));

        SuggestionResult hidden = denied.suggest(DefaultCommandServiceTest.invocation(
                "alchemy", Collections.singletonList(""), CommandSubjectType.PLAYER))
                .toCompletableFuture().join();

        assertTrue(hidden.suggestions().isEmpty());
        assertEquals(0, calls.get());
    }

    private static CommandDefinition guardedCommand(AtomicInteger calls) {
        CommandNode argument = DefaultCommandServiceTest.node(
                "target", null, okHandler(), Collections.<CommandNode>emptyList(),
                StandardArgumentTypes.string(), (invocation, arguments, remaining) -> {
                    calls.incrementAndGet();
                    return CompletableFuture.completedFuture(
                            SuggestionResult.of(Collections.singletonList("reload")));
                });
        CommandNode admin = DefaultCommandServiceTest.node(
                "admin", "g-test.admin", null, Collections.singletonList(argument), null, null);
        CommandNode root = DefaultCommandServiceTest.node(
                "alchemy", null, null, Collections.singletonList(admin), null, null);
        return DefaultCommandServiceTest.definition("alchemy", root);
    }

    private static CommandHandler okHandler() {
        return (invocation, arguments) -> CompletableFuture.completedFuture(
                CommandResult.success(DefaultCommandServiceTest.message("ok")));
    }

    private static DefaultCommandService service(PermissionService permissions) {
        return new DefaultCommandService(permissions, DefaultCommandServiceTest.localization(),
                Runnable::run, new ControlledTimeouts());
    }

    private static PermissionService granted(String... nodes) {
        Set<String> allowed = new HashSet<String>(java.util.Arrays.asList(nodes));
        return new PermissionService() {
            @Override public PermissionDecision check(PermissionRequest request) {
                return isAllowed(request)
                        ? PermissionDecision.allow("test")
                        : PermissionDecision.deny("test");
            }
            @Override public boolean isAllowed(PermissionRequest request) {
                return allowed.contains(request.node());
            }
            @Override public PermissionProviderRegistration register(PermissionProvider provider) {
                throw new UnsupportedOperationException();
            }
            @Override public PermissionHealth health() {
                return PermissionHealth.healthy(Collections.singletonList("test"));
            }
        };
    }

    private static DefaultCommandService service(ControlledTimeouts timeouts) {
        return new DefaultCommandService(DefaultCommandServiceTest.permission(true),
                DefaultCommandServiceTest.localization(), Runnable::run, timeouts);
    }

    private static xyz.gortex.gmcplugins.core.command.CommandDefinition command(
            CompletableFuture<SuggestionResult> pending) {
        CommandHandler handler = (invocation, arguments) ->
                CompletableFuture.completedFuture(CommandResult.success(
                        DefaultCommandServiceTest.message("ok")));
        CommandNode argument = DefaultCommandServiceTest.node(
                "action", null, handler, Collections.<CommandNode>emptyList(),
                StandardArgumentTypes.string(), (invocation, arguments, remaining) -> pending);
        CommandNode root = DefaultCommandServiceTest.node(
                "alchemy", null, null, Collections.singletonList(argument), null, null);
        return DefaultCommandServiceTest.definition("alchemy", root);
    }
}
