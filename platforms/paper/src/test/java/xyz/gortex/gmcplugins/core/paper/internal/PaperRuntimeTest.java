// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.paper.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.bukkit.Server;
import org.bukkit.command.Command;
import org.bukkit.command.CommandMap;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.ServicesManager;
import org.bukkit.scheduler.BukkitScheduler;
import org.bukkit.scheduler.BukkitTask;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import xyz.gortex.gmcplugins.core.GCoreApi;
import xyz.gortex.gmcplugins.core.GCoreServiceKeys;
import xyz.gortex.gmcplugins.core.command.ArgumentType;
import xyz.gortex.gmcplugins.core.command.CommandDefinition;
import xyz.gortex.gmcplugins.core.command.CommandHandler;
import xyz.gortex.gmcplugins.core.command.CommandNode;
import xyz.gortex.gmcplugins.core.command.CommandResult;
import xyz.gortex.gmcplugins.core.command.SuggestionProvider;
import xyz.gortex.gmcplugins.core.result.GCoreProblem;

class PaperRuntimeTest {
    @TempDir
    Path data;

    private final Map<String, Command> known = new HashMap<String, Command>();
    private final List<String> console = Collections.synchronizedList(new ArrayList<String>());
    private final List<LogRecord> logs = Collections.synchronizedList(new ArrayList<LogRecord>());

    @Test
    void assemblesServicesPublishesApiAndShutsDownInOrder() throws Exception {
        CommandMap map = Fakes.of(CommandMap.class)
                .on("register", args -> {
                    Command command = (Command) args[2];
                    known.put((String) args[0], command);
                    known.put(args[1] + ":" + args[0], command);
                    return Boolean.TRUE;
                })
                .on("getKnownCommands", args -> known)
                .build();
        ConsoleCommandSender sender = Fakes.of(ConsoleCommandSender.class)
                .returning("getName", "CONSOLE")
                .returning("hasPermission", false)
                .on("sendMessage", args -> {
                    console.add((String) args[0]);
                    return null;
                })
                .build();
        BukkitTask task = Fakes.of(BukkitTask.class).build();
        BukkitScheduler scheduler = Fakes.of(BukkitScheduler.class)
                .on("runTask", args -> {
                    ((Runnable) args[1]).run();
                    return task;
                })
                .returning("runTaskLater", task).returning("runTaskTimer", task)
                .build();
        PluginManager plugins = Fakes.of(PluginManager.class).build();
        ServicesManager services = Fakes.of(ServicesManager.class).build();
        Server server = Fakes.of(Server.class)
                .returning("getName", "Purpur")
                .returning("getBukkitVersion", "1.16.5-R0.1-SNAPSHOT")
                .returning("isPrimaryThread", true)
                .returning("getCommandMap", map)
                .returning("getConsoleSender", sender)
                .returning("getScheduler", scheduler)
                .returning("getPluginManager", plugins)
                .returning("getServicesManager", services)
                .build();
        Logger logger = Logger.getLogger("g-core-runtime-test-" + System.nanoTime());
        logger.setUseParentHandlers(false);
        logger.addHandler(new Handler() {
            @Override public void publish(LogRecord record) { logs.add(record); }
            @Override public void flush() { }
            @Override public void close() { }
        });
        Plugin plugin = Fakes.of(Plugin.class)
                .returning("getServer", server)
                .returning("getLogger", logger)
                .returning("getDataFolder", data.toFile())
                .returning("getName", "G-Core")
                .returning("isEnabled", true)
                .build();

        PaperRuntime runtime = PaperRuntime.start(plugin);
        runtime.initialReload().toCompletableFuture().get(10, TimeUnit.SECONDS);

        Fakes.Call published = Fakes.calls(services, "register").get(0);
        assertSame(GCoreApi.class, published.arg(0));
        GCoreApi api = published.arg(1);
        assertSame(runtime.api(), api);
        assertNotNull(api.services().require(GCoreServiceKeys.CONFIGURATION));
        assertNotNull(api.services().require(GCoreServiceKeys.LOCALIZATION));
        assertNotNull(api.services().require(GCoreServiceKeys.PERMISSIONS));
        assertNotNull(api.services().require(GCoreServiceKeys.DATABASE));
        assertTrue(java.nio.file.Files.isRegularFile(data.resolve("configs/gcore/databases.yml")));
        assertEquals(3, Fakes.calls(plugins, "registerEvents").size());
        assertNotNull(api.services().require(GCoreServiceKeys.EVENTS));
        assertTrue(java.nio.file.Files.isRegularFile(data.resolve("configs/gcore/messaging.yml")));
        waitFor(() -> api.services().require(GCoreServiceKeys.MESSAGING).status()
                == xyz.gortex.gmcplugins.core.messaging.MessagingStatus.LOCAL_ONLY);

        api.services().require(GCoreServiceKeys.COMMANDS).register(definition());
        assertTrue(known.get("g-test:alchemy").execute(sender, "alchemy", new String[0]));
        waitFor(() -> !console.isEmpty());
        assertEquals("Недостаточно прав.", console.get(0));

        runtime.close();
        runtime.close();
        assertEquals(1, Fakes.calls(services, "unregister").size());
        assertNull(known.get("g-test:alchemy"));
        assertThrows(RuntimeException.class, () -> api.services().require(GCoreServiceKeys.COMMANDS));
    }

    @Test
    void platformLoggerWritesProblemCodeAndCorrelationOnly() {
        Logger logger = Logger.getLogger("g-core-logger-test-" + System.nanoTime());
        logger.setUseParentHandlers(false);
        logger.addHandler(new Handler() {
            @Override public void publish(LogRecord record) { logs.add(record); }
            @Override public void flush() { }
            @Override public void close() { }
        });
        JulPlatformLogger platform = new JulPlatformLogger(logger);
        platform.info("ready");
        platform.warn("slow", null);
        platform.error("broken", new IllegalStateException("x"));
        platform.problem(GCoreProblem.of("COMMAND_INTERNAL_ERROR", "gcore.error.command.internal-error")
                .withContext(Collections.singletonMap("player", "Steve")).withCorrelationId("c0ffee"));
        platform.problem(GCoreProblem.of("COMMAND_UNAVAILABLE", "gcore.error.command.unavailable"));
        assertEquals("ready", logs.get(0).getMessage());
        assertEquals("G-Core problem COMMAND_INTERNAL_ERROR [c0ffee]", logs.get(3).getMessage());
        assertEquals("G-Core problem COMMAND_UNAVAILABLE", logs.get(4).getMessage());
    }

    private static void waitFor(java.util.function.BooleanSupplier condition) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > deadline) throw new AssertionError("condition not met");
            Thread.sleep(10L);
        }
    }

    private static CommandDefinition definition() {
        CommandHandler handler = (invocation, arguments) ->
                CompletableFuture.completedFuture(CommandResult.success(null));
        CommandNode root = new CommandNode() {
            @Override public String name() { return "alchemy"; }
            @Override public Optional<ArgumentType<?>> argumentType() { return Optional.empty(); }
            @Override public boolean optional() { return false; }
            @Override public List<CommandNode> children() { return Collections.emptyList(); }
            @Override public Optional<String> permission() { return Optional.of("g-test.alchemy"); }
            @Override public Optional<CommandHandler> handler() { return Optional.of(handler); }
            @Override public Optional<SuggestionProvider> suggestionProvider() { return Optional.empty(); }
        };
        return new CommandDefinition() {
            @Override public String namespace() { return "g-test"; }
            @Override public String name() { return "alchemy"; }
            @Override public Set<String> aliases() { return Collections.emptySet(); }
            @Override public CommandNode root() { return root; }
        };
    }
}
