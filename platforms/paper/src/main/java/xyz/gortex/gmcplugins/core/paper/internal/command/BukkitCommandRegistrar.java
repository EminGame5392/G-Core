// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.paper.internal.command;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.function.BiConsumer;
import org.bukkit.Server;
import org.bukkit.command.CommandMap;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import xyz.gortex.gmcplugins.core.command.CommandDefinition;
import xyz.gortex.gmcplugins.core.command.CommandService;
import xyz.gortex.gmcplugins.core.paper.internal.text.PaperMessenger;

/**
 * Registers G-Core commands in the Paper command map. The namespace of the owning
 * definition is the fallback prefix, so {@code /g-alchemist:alchemy} always works even
 * when another plugin already owns {@code /alchemy}. Map changes run on the server thread.
 */
public final class BukkitCommandRegistrar implements CommandRegistrar, AutoCloseable {
    private final Server server;
    private final Plugin plugin;
    private final Executor mainThread;
    private final BiConsumer<String, Throwable> failures;
    private final Map<String, BridgedCommand> byLabel = new ConcurrentHashMap<String, BridgedCommand>();
    private volatile CommandService service;
    private volatile PaperMessenger messenger;

    public BukkitCommandRegistrar(Server server, Plugin plugin, Executor mainThread,
            BiConsumer<String, Throwable> failures) {
        this.server = Objects.requireNonNull(server, "server");
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.mainThread = Objects.requireNonNull(mainThread, "mainThread");
        this.failures = Objects.requireNonNull(failures, "failures");
    }

    /** Completes the cycle service → registrar → command once both exist. */
    public void bind(CommandService published, PaperMessenger output) {
        this.service = Objects.requireNonNull(published, "published");
        this.messenger = Objects.requireNonNull(output, "output");
    }

    @Override
    public AutoCloseable install(CommandDefinition definition) {
        CommandService currentService = Objects.requireNonNull(service, "command service is not bound");
        BridgedCommand command = new BridgedCommand(plugin, definition, currentService,
                Objects.requireNonNull(messenger, "messenger is not bound"), mainThread, failures);
        mainThread.execute(() -> add(command));
        return () -> mainThread.execute(() -> remove(command));
    }

    /** Looks up a command by label, alias or {@code namespace:label} without the slash. */
    public BridgedCommand find(String label) {
        return byLabel.get(label.toLowerCase(Locale.ROOT));
    }

    @Override
    public void close() {
        for (BridgedCommand command : new ArrayList<BridgedCommand>(byLabel.values())) remove(command);
    }

    private void add(BridgedCommand command) {
        CommandMap map = server.getCommandMap();
        String namespace = command.definition().namespace();
        if (!map.register(command.getName(), namespace, command)) {
            failures.accept("Command label /" + command.getName() + " is taken; use /" + namespace
                    + ":" + command.getName(), null);
        }
        for (String label : labels(command)) byLabel.put(label, command);
        syncPlayers();
    }

    private void remove(BridgedCommand command) {
        CommandMap map = server.getCommandMap();
        command.unregister(map);
        map.getKnownCommands().values().removeIf(value -> value == command);
        byLabel.values().removeIf(value -> value == command);
        syncPlayers();
    }

    private static List<String> labels(BridgedCommand command) {
        List<String> labels = new ArrayList<String>();
        String namespace = command.definition().namespace();
        labels.add(command.getName());
        labels.add(namespace + ":" + command.getName());
        for (String alias : command.getAliases()) {
            labels.add(alias);
            labels.add(namespace + ":" + alias);
        }
        return labels;
    }

    private void syncPlayers() {
        for (Player player : server.getOnlinePlayers()) player.updateCommands();
    }
}
