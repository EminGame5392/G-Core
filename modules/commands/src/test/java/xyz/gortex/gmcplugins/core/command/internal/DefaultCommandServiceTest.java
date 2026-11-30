// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.command.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import xyz.gortex.gmcplugins.core.GCoreServiceKeys;
import xyz.gortex.gmcplugins.core.command.ArgumentType;
import xyz.gortex.gmcplugins.core.command.CommandDefinition;
import xyz.gortex.gmcplugins.core.command.CommandHandler;
import xyz.gortex.gmcplugins.core.command.CommandInvocation;
import xyz.gortex.gmcplugins.core.command.CommandNode;
import xyz.gortex.gmcplugins.core.command.CommandRegistration;
import xyz.gortex.gmcplugins.core.command.CommandResult;
import xyz.gortex.gmcplugins.core.command.CommandSubject;
import xyz.gortex.gmcplugins.core.command.CommandSubjectType;
import xyz.gortex.gmcplugins.core.command.SuggestionProvider;
import xyz.gortex.gmcplugins.core.localization.LocaleContext;
import xyz.gortex.gmcplugins.core.localization.LocalizedMessage;
import xyz.gortex.gmcplugins.core.localization.LocalizationService;
import xyz.gortex.gmcplugins.core.localization.MessageArguments;
import xyz.gortex.gmcplugins.core.localization.MessageKey;
import xyz.gortex.gmcplugins.core.permission.PermissionDecision;
import xyz.gortex.gmcplugins.core.permission.PermissionHealth;
import xyz.gortex.gmcplugins.core.permission.PermissionProvider;
import xyz.gortex.gmcplugins.core.permission.PermissionProviderRegistration;
import xyz.gortex.gmcplugins.core.permission.PermissionRequest;
import xyz.gortex.gmcplugins.core.permission.PermissionService;
import xyz.gortex.gmcplugins.core.runtime.module.ModuleRuntime;
import xyz.gortex.gmcplugins.core.runtime.service.MutableServiceRegistry;

class DefaultCommandServiceTest {
    @Test
    void permissionIsCheckedBeforeHandler() {
        AtomicBoolean called = new AtomicBoolean();
        DefaultCommandService service = service(false);
        service.register(definition("alchemy", "g-alchemist.use", (invocation, arguments) -> {
            called.set(true);
            return CompletableFuture.completedFuture(CommandResult.success(message("ok")));
        }));

        CommandResult result = service.execute(invocation("alchemy", Collections.emptyList(),
                CommandSubjectType.PLAYER)).toCompletableFuture().join();

        assertEquals("COMMAND_PERMISSION_DENIED", result.problem().get().code());
        assertFalse(called.get());
    }

    @Test
    void executesSuccessAndRejectsUnavailableOrInvalidInput() {
        DefaultCommandService service = service(true);
        service.register(definition("alchemy", null, (invocation, arguments) ->
                CompletableFuture.completedFuture(CommandResult.success(message("ok")))));

        assertEquals(CommandResult.Status.SUCCESS, service.execute(invocation(
                "alchemy", Collections.emptyList(), CommandSubjectType.CONSOLE))
                .toCompletableFuture().join().status());
        assertEquals("COMMAND_INVALID_USAGE", service.execute(invocation(
                "alchemy", Collections.singletonList("extra"), CommandSubjectType.REMOTE_CONSOLE))
                .toCompletableFuture().join().problem().get().code());
        assertEquals("COMMAND_UNAVAILABLE", service.execute(invocation(
                "missing", Collections.emptyList(), CommandSubjectType.OTHER))
                .toCompletableFuture().join().problem().get().code());

        CommandRegistration registration = service.register(definition("closed", null,
                (invocation, arguments) -> CompletableFuture.completedFuture(
                        CommandResult.success(message("ok")))));
        registration.close();
        assertEquals("COMMAND_UNAVAILABLE", service.execute(invocation(
                "closed", Collections.emptyList(), CommandSubjectType.COMMAND_BLOCK))
                .toCompletableFuture().join().problem().get().code());
    }

    @Test
    void handlerFailureHasOpaqueCorrelationId() {
        DefaultCommandService service = service(true);
        service.register(definition("broken", null, (invocation, arguments) -> {
            throw new IllegalStateException("secret implementation detail");
        }));

        CommandResult result = service.execute(invocation(
                "broken", Collections.emptyList(), CommandSubjectType.PLAYER))
                .toCompletableFuture().join();

        assertEquals("INTERNAL_ERROR", result.problem().get().code());
        assertTrue(result.problem().get().correlationId().isPresent());
        assertFalse(result.problem().get().messageKey().contains("secret"));
    }

    @Test
    void handlersAndSuggestionProvidersUseSeparateExecutors() {
        List<String> trace = new java.util.ArrayList<String>();
        java.util.concurrent.Executor handlers = task -> {
            trace.add("handler-executor");
            task.run();
        };
        java.util.concurrent.Executor suggestions = task -> {
            trace.add("suggestion-executor");
            task.run();
        };
        DefaultCommandService service = new DefaultCommandService(permission(true), localization(),
                handlers, suggestions, new ControlledTimeouts());
        CommandNode argument = node("effect", null, (invocation, arguments) ->
                CompletableFuture.completedFuture(CommandResult.success(message("ok"))),
                Collections.<CommandNode>emptyList(),
                xyz.gortex.gmcplugins.core.command.internal.argument.StandardArgumentTypes.string(),
                (invocation, arguments, remaining) -> CompletableFuture.completedFuture(
                        xyz.gortex.gmcplugins.core.command.SuggestionResult.of(
                                Collections.singletonList("speed"))));
        service.register(definition("alchemy",
                node("alchemy", null, null, Collections.singletonList(argument), null, null)));

        service.execute(invocation("alchemy", Collections.singletonList("speed"),
                CommandSubjectType.PLAYER)).toCompletableFuture().join();
        service.suggest(invocation("alchemy", Collections.singletonList("sp"),
                CommandSubjectType.PLAYER)).toCompletableFuture().join();

        assertEquals(java.util.Arrays.asList("handler-executor", "suggestion-executor"), trace);
    }

    @Test
    void modulePublishesAndRemovesCommandService() {
        MutableServiceRegistry services = new MutableServiceRegistry();
        CommandModule module = new CommandModule(
                permission(true), localization(), Runnable::run, new ControlledTimeouts());
        ModuleRuntime runtime = new ModuleRuntime(Collections.singletonList(module), services);

        runtime.start();
        assertTrue(services.find(GCoreServiceKeys.COMMANDS).isPresent());
        runtime.close();
        assertFalse(services.find(GCoreServiceKeys.COMMANDS).isPresent());
    }

    static DefaultCommandService service(boolean allowed) {
        return new DefaultCommandService(
                permission(allowed), localization(), Runnable::run, new ControlledTimeouts());
    }

    static CommandDefinition definition(String name, String permission, CommandHandler handler) {
        CommandNode root = node(name, permission, handler, Collections.<CommandNode>emptyList(), null, null);
        return definition(name, root);
    }

    static CommandDefinition definition(String name, CommandNode root) {
        return new CommandDefinition() {
            @Override public String namespace() { return "g-test"; }
            @Override public String name() { return name; }
            @Override public Set<String> aliases() { return Collections.emptySet(); }
            @Override public CommandNode root() { return root; }
        };
    }

    static CommandNode node(String name, String permission, CommandHandler handler,
            List<CommandNode> children, ArgumentType<?> type, SuggestionProvider suggestions) {
        return new CommandNode() {
            @Override public String name() { return name; }
            @Override public Optional<ArgumentType<?>> argumentType() { return Optional.ofNullable(type); }
            @Override public boolean optional() { return false; }
            @Override public List<CommandNode> children() { return children; }
            @Override public Optional<String> permission() { return Optional.ofNullable(permission); }
            @Override public Optional<CommandHandler> handler() { return Optional.ofNullable(handler); }
            @Override public Optional<SuggestionProvider> suggestionProvider() { return Optional.ofNullable(suggestions); }
        };
    }

    static CommandInvocation invocation(String command, List<String> input, CommandSubjectType type) {
        return CommandInvocation.of(CommandSubject.of(type, "Tester", null), command, input,
                LocaleContext.of(null, null, new Locale("ru", "RU"), false));
    }

    static LocalizedMessage message(String key) {
        return LocalizedMessage.of(MessageKey.of("g-test", key), MessageArguments.empty());
    }

    static LocalizationService localization() {
        return new LocalizationService() {
            @Override public LocalizedMessage message(MessageKey key, MessageArguments arguments) {
                return LocalizedMessage.of(key, arguments);
            }
            @Override public String renderPlain(LocalizedMessage message, LocaleContext context) {
                return message.key().value();
            }
        };
    }

    static PermissionService permission(boolean allowed) {
        return new PermissionService() {
            @Override public PermissionDecision check(PermissionRequest request) {
                return allowed ? PermissionDecision.allow("test") : PermissionDecision.deny("test");
            }
            @Override public boolean isAllowed(PermissionRequest request) { return allowed; }
            @Override public PermissionProviderRegistration register(PermissionProvider provider) {
                throw new UnsupportedOperationException();
            }
            @Override public PermissionHealth health() {
                return PermissionHealth.healthy(Collections.singletonList("test"));
            }
        };
    }
}
