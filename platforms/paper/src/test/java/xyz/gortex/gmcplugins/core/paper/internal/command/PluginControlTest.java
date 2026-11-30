// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only
// gortex | https://g-world.fun

package xyz.gortex.gmcplugins.core.paper.internal.command;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Logger;
import org.bukkit.Server;
import org.bukkit.command.CommandMap;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginDescriptionFile;
import org.bukkit.plugin.PluginManager;
import org.junit.jupiter.api.Test;
import xyz.gortex.gmcplugins.core.paper.internal.Fakes;

class PluginControlTest {
    private final AtomicInteger disables = new AtomicInteger();
    private final AtomicInteger enables = new AtomicInteger();
    private final AtomicBoolean running = new AtomicBoolean(true);
    private final PluginDescriptionFile alchemistDescription = new PluginDescriptionFile(
            "G-Alchemist", "1.0", "test.Main");
    private final Plugin alchemist = Fakes.of(Plugin.class)
            .returning("getName", "G-Alchemist").returning("getDescription", alchemistDescription)
            .on("isEnabled", args -> running.get()).build();
    private final PluginManager manager = Fakes.of(PluginManager.class)
            .on("getPlugins", args -> new Plugin[] {alchemist, core()})
            .on("disablePlugin", args -> { disables.incrementAndGet(); running.set(false); return null; })
            .on("enablePlugin", args -> { enables.incrementAndGet(); running.set(true); return null; }).build();
    private final Server server = Fakes.of(Server.class).returning("getPluginManager", manager)
            .returning("getCommandMap", Fakes.of(CommandMap.class)
                    .returning("getKnownCommands", Collections.emptyMap()).build()).build();
    private final Plugin owner = Fakes.of(Plugin.class).returning("getName", "G-Core")
            .returning("getDescription", new PluginDescriptionFile("G-Core", "1.0", "test.Core"))
            .returning("getServer", server).returning("getLogger", Logger.getAnonymousLogger())
            .returning("isEnabled", true).build();
    private final PluginControl control = new PluginControl(owner, null, Arrays.asList("g-alchemist", "G-Core"));
    private final ConsoleCommandSender console = Fakes.of(ConsoleCommandSender.class)
            .returning("hasPermission", true).build();

    private Plugin core() { return owner; }

    @Test
    void onlyConsoleCanRestartAllowlistedPluginAndCannotRestartCore() {
        Player player = Fakes.of(Player.class).returning("hasPermission", true).build();
        control.onCommand(player, null, "gcore", new String[] {"plugin", "restart", "G-Alchemist"});
        assertEquals(0, disables.get());
        control.onCommand(console, null, "gcore", new String[] {"plugin", "restart", "G-Core"});
        assertEquals(0, disables.get());
        command("restart", "g-alchemist");
        assertEquals(1, disables.get());
        assertEquals(1, enables.get());
        assertTrue(running.get());
        command("disable", "G-Alchemist");
        assertFalse(running.get());
        command("enable", "G-Alchemist");
        assertTrue(running.get());
    }

    @Test
    void reportsReadOnlyCommandsAndFiltersMutatingCompletions() {
        control.onCommand(console, null, "gcore", new String[] {"plugin", "list"});
        command("info", "G-Alchemist");
        command("deps", "G-Alchemist");
        command("usage", "G-Alchemist");
        command("lookup", "/alchemist");
        command("info", "missing");
        assertEquals(6, Fakes.calls(console, "sendMessage").size());
        assertEquals(Collections.singletonList("G-Alchemist"),
                control.onTabComplete(console, null, "gcore", new String[] {"plugin", "restart", "G-"}));
        Player player = Fakes.of(Player.class).returning("hasPermission", true).build();
        assertFalse(control.onTabComplete(player, null, "gcore", new String[] {"plugin", ""}).contains("restart"));
        assertEquals(0, disables.get());
    }

    private void command(String action, String argument) {
        control.onCommand(console, null, "gcore", new String[] {"plugin", action, argument});
    }
}
