// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.paper.internal.command;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandMap;
import org.bukkit.command.CommandSender;

/**
 * Command map with the label rules of Bukkit's SimpleCommandMap: the {@code prefix:label}
 * entry is always added, plain label and aliases only when free. SimpleCommandMap itself
 * needs server-only timings classes.
 */
final class TestCommandMap implements CommandMap {
    private final Map<String, Command> known = new HashMap<String, Command>();

    @Override
    public void registerAll(String fallbackPrefix, List<Command> commands) {
        for (Command command : commands) register(fallbackPrefix, command);
    }

    @Override
    public boolean register(String label, String fallbackPrefix, Command command) {
        String lower = label.toLowerCase(Locale.ROOT);
        String prefix = fallbackPrefix.toLowerCase(Locale.ROOT);
        boolean registered = !known.containsKey(lower);
        if (registered) known.put(lower, command);
        known.put(prefix + ":" + lower, command);
        for (String alias : command.getAliases()) {
            String aliasLower = alias.toLowerCase(Locale.ROOT);
            if (!known.containsKey(aliasLower)) known.put(aliasLower, command);
            known.put(prefix + ":" + aliasLower, command);
        }
        if (!registered) command.setLabel(prefix + ":" + lower);
        command.register(this);
        return registered;
    }

    @Override
    public boolean register(String fallbackPrefix, Command command) {
        return register(command.getName(), fallbackPrefix, command);
    }

    @Override
    public boolean dispatch(CommandSender sender, String commandLine) {
        String[] parts = commandLine.split(" ", -1);
        Command command = getCommand(parts[0]);
        if (command == null) return false;
        return command.execute(sender, parts[0], Arrays.copyOfRange(parts, 1, parts.length));
    }

    @Override public void clearCommands() { known.clear(); }

    @Override public Command getCommand(String name) { return known.get(name.toLowerCase(Locale.ROOT)); }

    @Override
    public List<String> tabComplete(CommandSender sender, String cmdLine) {
        return Collections.emptyList();
    }

    @Override
    public List<String> tabComplete(CommandSender sender, String cmdLine, Location location) {
        return Collections.emptyList();
    }

    @Override public Map<String, Command> getKnownCommands() { return known; }
}
