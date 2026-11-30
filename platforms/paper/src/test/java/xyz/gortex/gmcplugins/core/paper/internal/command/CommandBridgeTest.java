// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.paper.internal.command;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.destroystokyo.paper.event.server.AsyncTabCompleteEvent;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import org.bukkit.Server;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import xyz.gortex.gmcplugins.core.command.CommandDefinition;
import xyz.gortex.gmcplugins.core.command.CommandHandler;
import xyz.gortex.gmcplugins.core.command.CommandInvocation;
import xyz.gortex.gmcplugins.core.command.CommandNode;
import xyz.gortex.gmcplugins.core.command.CommandRegistration;
import xyz.gortex.gmcplugins.core.command.CommandResult;
import xyz.gortex.gmcplugins.core.command.CommandService;
import xyz.gortex.gmcplugins.core.command.SuggestionProvider;
import xyz.gortex.gmcplugins.core.command.SuggestionResult;
import xyz.gortex.gmcplugins.core.paper.internal.Fakes;
import xyz.gortex.gmcplugins.core.paper.internal.TestText;
import xyz.gortex.gmcplugins.core.result.GCoreProblem;

class CommandBridgeTest {
    private final List<String> failures = new ArrayList<String>();
    private final List<String> output = new ArrayList<String>();
    private final RecordingService service = new RecordingService();
    private TestCommandMap map;
    private Player online;
    private BukkitCommandRegistrar registrar;
    private BridgingCommandService bridge;

    @BeforeEach
    void setUp() {
        online = Fakes.of(Player.class).build();
        map = new TestCommandMap();
        Server server = Fakes.of(Server.class)
                .returning("getCommandMap", map)
                .on("getOnlinePlayers", args -> Collections.singletonList(online))
                .build();
        Plugin plugin = Fakes.of(Plugin.class).returning("getName", "G-Core").build();
        registrar = new BukkitCommandRegistrar(server, plugin, Runnable::run,
                (message, failure) -> failures.add(message));
        bridge = new BridgingCommandService(service, registrar, (message, failure) -> failures.add(message));
        registrar.bind(bridge, TestText.messenger());
    }

    @Test
    void registrationInstallsLabelsAndCloseRemovesThem() {
        CommandRegistration registration = bridge.register(definition("alchemy", "alc"));

        Command command = map.getCommand("alchemy");
        assertTrue(command instanceof BridgedCommand);
        assertSame(command, map.getCommand("g-test:alchemy"));
        assertSame(command, map.getCommand("alc"));
        assertSame(command, registrar.find("G-TEST:ALC"));
        assertEquals("g-test.alchemy", command.getPermission());
        assertEquals("G-Core", ((BridgedCommand) command).getPlugin().getName());
        assertEquals("alchemy", registration.definition().name());
        assertEquals(1, Fakes.calls(online, "updateCommands").size());

        registration.close();
        registration.close();
        assertNull(map.getCommand("alchemy"));
        assertNull(map.getCommand("g-test:alc"));
        assertNull(registrar.find("alchemy"));
        assertEquals(1, service.closed);
        assertEquals(2, Fakes.calls(online, "updateCommands").size());
    }

    @Test
    void takenLabelKeepsNamespacedFallback() {
        map.register("alchemy", "other", new Command("alchemy") {
            @Override public boolean execute(CommandSender sender, String label, String[] args) { return true; }
        });
        bridge.register(definition("alchemy"));
        assertTrue(map.getCommand("g-test:alchemy") instanceof BridgedCommand);
        assertFalse(map.getCommand("alchemy") instanceof BridgedCommand);
        assertTrue(failures.get(0).contains("/g-test:alchemy"));
    }

    @Test
    void installationFailureRollsBackRuntimeRegistration() {
        BridgingCommandService failing = new BridgingCommandService(service, definition -> {
            throw new IllegalStateException("map closed");
        }, (message, failure) -> failures.add(message));
        assertThrows(IllegalStateException.class, () -> failing.register(definition("alchemy")));
        assertEquals(1, service.closed);
    }

    @Test
    void removalFailureIsReportedAndRuntimeRegistrationStillCloses() {
        BridgingCommandService failing = new BridgingCommandService(service, definition -> () -> {
            throw new Exception("gone");
        }, (message, failure) -> failures.add(message));
        failing.register(definition("alchemy")).close();
        assertEquals(1, service.closed);
        assertEquals(Collections.singletonList("Platform command removal failed: alchemy"), failures);
    }

    @Test
    void unboundRegistrarRejectsInstallation() {
        BukkitCommandRegistrar unbound = new BukkitCommandRegistrar(Fakes.of(Server.class).build(),
                Fakes.of(Plugin.class).build(), Runnable::run, (message, failure) -> failures.add(message));
        assertThrows(NullPointerException.class, () -> unbound.install(definition("alchemy")));
    }

    @Test
    void executionSendsResultAndReportsFailures() {
        bridge.register(definition("alchemy"));
        ConsoleCommandSender console = console();

        service.result = CompletableFuture.completedFuture(CommandResult.success(TestText.message("done")));
        assertTrue(map.dispatch(console, "alchemy  mix   fire"));
        assertEquals(Arrays.asList("mix", "fire"), service.lastInvocation.input());
        assertEquals(Collections.singletonList("done"), output);

        CompletableFuture<CommandResult> broken = new CompletableFuture<CommandResult>();
        broken.completeExceptionally(new IllegalStateException("boom"));
        service.result = broken;
        map.dispatch(console, "alchemy");
        assertEquals("G-Core command failed: alchemy", failures.get(failures.size() - 1));

        service.throwOnExecute = true;
        map.dispatch(console, "alchemy");
        assertEquals("G-Core command dispatch failed: alchemy", failures.get(failures.size() - 1));
    }

    @Test
    void problemResultSendsLocalizedProblemAndCorrelation() {
        bridge.register(definition("alchemy"));
        service.result = CompletableFuture.completedFuture(CommandResult.failure(
                GCoreProblem.of("COMMAND_INTERNAL_ERROR", "gcore.error.command.internal-error")
                        .withCorrelationId("c0ffee")));
        map.dispatch(console(), "alchemy");
        assertEquals(Arrays.asList("gcore.error.command.internal-error", "gcore.error.correlation"), output);
    }

    @Test
    void synchronousTabCompleteReturnsOnlyCompletedSuggestions() {
        bridge.register(definition("alchemy"));
        BridgedCommand command = registrar.find("alchemy");
        service.suggestion = CompletableFuture.completedFuture(SuggestionResult.of(Arrays.asList("fire", "fish")));
        assertEquals(Arrays.asList("fire", "fish"), command.tabComplete(console(), "alchemy", new String[] {"f"}));
        assertEquals(Collections.singletonList("f"), service.lastInvocation.input());

        service.suggestion = new CompletableFuture<SuggestionResult>();
        assertEquals(Collections.emptyList(), command.tabComplete(console(), "alchemy", new String[] {"f"}));

        service.throwOnSuggest = true;
        assertEquals(Collections.emptyList(), command.tabComplete(console(), "alchemy", new String[] {"f"}));
    }

    @Test
    void asyncTabCompleteAnswersOnlyGCoreCommands() {
        bridge.register(definition("alchemy"));
        TabCompleteListener listener = new TabCompleteListener(registrar);
        service.suggestion = CompletableFuture.completedFuture(SuggestionResult.of(Arrays.asList("fire")));

        AsyncTabCompleteEvent ours = event("/g-test:alchemy mix f", true);
        listener.onAsyncTabComplete(ours);
        assertTrue(ours.isHandled());
        assertEquals(Collections.singletonList("fire"), ours.getCompletions());
        assertEquals(Arrays.asList("mix", "f"), service.lastInvocation.input());

        AsyncTabCompleteEvent foreign = event("/other:alchemy f", true);
        listener.onAsyncTabComplete(foreign);
        assertFalse(foreign.isHandled());

        AsyncTabCompleteEvent chat = event("alchemy f", false);
        listener.onAsyncTabComplete(chat);
        assertFalse(chat.isHandled());

        AsyncTabCompleteEvent typingLabel = event("/alch", true);
        listener.onAsyncTabComplete(typingLabel);
        assertFalse(typingLabel.isHandled());

        service.suggestion = new CompletableFuture<SuggestionResult>();
        AsyncTabCompleteEvent slow = event("/alchemy f", true);
        long started = System.nanoTime();
        listener.onAsyncTabComplete(slow);
        assertTrue(System.nanoTime() - started >= TabCompleteListener.WAIT_MILLIS * 1_000_000L);
        assertTrue(slow.isHandled());
        assertEquals(Collections.emptyList(), slow.getCompletions());
    }

    @Test
    void asyncTabCompleteStopsWhenInterrupted() {
        bridge.register(definition("alchemy"));
        service.suggestion = new CompletableFuture<SuggestionResult>();
        AsyncTabCompleteEvent event = event("/alchemy f", true);
        Thread.currentThread().interrupt();
        try {
            new TabCompleteListener(registrar).onAsyncTabComplete(event);
            assertTrue(Thread.interrupted());
        } finally {
            Thread.interrupted();
        }
        assertFalse(event.isHandled());
    }

    @Test
    void closeRemovesEveryInstalledCommand() {
        bridge.register(definition("alchemy"));
        bridge.register(definition("brew", "br"));
        registrar.close();
        assertNull(map.getCommand("alchemy"));
        assertNull(map.getCommand("br"));
        assertNull(registrar.find("brew"));
    }

    private AsyncTabCompleteEvent event(String buffer, boolean command) {
        AsyncTabCompleteEvent event = new AsyncTabCompleteEvent(console(), new ArrayList<String>(), buffer,
                command, null);
        assertNotNull(event.getBuffer());
        return event;
    }

    private ConsoleCommandSender console() {
        return Fakes.of(ConsoleCommandSender.class)
                .returning("getName", "CONSOLE")
                .on("sendMessage", args -> {
                    output.add((String) args[0]);
                    return null;
                })
                .build();
    }

    static CommandDefinition definition(String name, String... aliases) {
        CommandHandler handler = (invocation, arguments) ->
                CompletableFuture.completedFuture(CommandResult.success(null));
        CommandNode root = new CommandNode() {
            @Override public String name() { return name; }
            @Override public Optional<xyz.gortex.gmcplugins.core.command.ArgumentType<?>> argumentType() {
                return Optional.empty();
            }
            @Override public boolean optional() { return false; }
            @Override public List<CommandNode> children() { return Collections.emptyList(); }
            @Override public Optional<String> permission() { return Optional.of("g-test." + name); }
            @Override public Optional<CommandHandler> handler() { return Optional.of(handler); }
            @Override public Optional<SuggestionProvider> suggestionProvider() { return Optional.empty(); }
        };
        Set<String> aliasSet = new LinkedHashSet<String>(Arrays.asList(aliases));
        return new CommandDefinition() {
            @Override public String namespace() { return "g-test"; }
            @Override public String name() { return name; }
            @Override public Set<String> aliases() { return aliasSet; }
            @Override public CommandNode root() { return root; }
        };
    }

    static final class RecordingService implements CommandService {
        CompletionStage<CommandResult> result = CompletableFuture.completedFuture(CommandResult.success(null));
        CompletionStage<SuggestionResult> suggestion =
                CompletableFuture.completedFuture(SuggestionResult.of(Collections.<String>emptyList()));
        CommandInvocation lastInvocation;
        boolean throwOnExecute;
        boolean throwOnSuggest;
        int closed;

        @Override
        public CommandRegistration register(CommandDefinition definition) {
            return new CommandRegistration() {
                @Override public CommandDefinition definition() { return definition; }
                @Override public void close() { closed++; }
            };
        }

        @Override
        public CompletionStage<CommandResult> execute(CommandInvocation invocation) {
            lastInvocation = invocation;
            if (throwOnExecute) throw new IllegalStateException("closed");
            return result;
        }

        @Override
        public CompletionStage<SuggestionResult> suggest(CommandInvocation invocation) {
            lastInvocation = invocation;
            if (throwOnSuggest) throw new IllegalStateException("closed");
            return suggestion;
        }
    }
}
