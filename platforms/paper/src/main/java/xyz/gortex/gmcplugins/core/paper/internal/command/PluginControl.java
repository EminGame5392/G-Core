// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only
// gortex | https://g-world.fun

package xyz.gortex.gmcplugins.core.paper.internal.command;

import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.logging.Level;
import java.util.stream.Collectors;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.command.PluginIdentifiableCommand;
import org.bukkit.command.TabCompleter;
import org.bukkit.plugin.Plugin;
import xyz.gortex.gmcplugins.core.config.ConfigurationService;

public final class PluginControl implements CommandExecutor, TabCompleter {
    private static final List<String> READ = Arrays.asList("list", "info", "deps", "usage", "lookup");
    private static final List<String> WRITE = Arrays.asList("reload-config", "enable", "disable", "restart");
    private final Plugin owner;
    private final ConfigurationService configurations;
    private final Set<String> allowed;
    private boolean changing;

    public PluginControl(Plugin owner, ConfigurationService configurations, Collection<String> allowed) {
        this.owner = owner;
        this.configurations = configurations;
        this.allowed = allowed.stream().map(PluginControl::normalize).collect(Collectors.toSet());
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("gcore.plugin.inspect")) {
            return answer(sender, "Нет права gcore.plugin.inspect.");
        }
        if (args.length < 2 || !"plugin".equalsIgnoreCase(args[0])) {
            return answer(sender, "/gcore plugin list | info | deps | usage | lookup");
        }
        String action = normalize(args[1]);
        if (WRITE.contains(action) && !canChange(sender)) {
            return answer(sender, "Команда доступна только консоли с правом gcore.plugin.manage.");
        }
        if ("list".equals(action) && args.length == 2) {
            return answer(sender, plugins().stream().map(PluginControl::status).collect(Collectors.joining(", ")));
        }
        if ("reload-config".equals(action) && args.length == 2) {
            configurations.reloadAll().whenComplete((result, failure) -> {
                if (owner.isEnabled()) {
                    owner.getServer().getScheduler().runTask(owner, () -> answer(sender,
                            failure != null ? "Не удалось перечитать настройки G-Core."
                            : result.applied() ? "Настройки G-Core применены."
                            : "Настройки отклонены: " + result.problem().get().code()));
                }
            });
            return true;
        }
        if (args.length != 3 || (!READ.contains(action) && !WRITE.contains(action))) {
            return answer(sender, "Укажи действие и имя: /gcore plugin <действие> <имя>");
        }
        if ("lookup".equals(action)) {
            String commandName = normalize(args[2].startsWith("/") ? args[2].substring(1) : args[2]);
            Command found = owner.getServer().getCommandMap().getCommand(commandName);
            Plugin candidate = commandOwner(found);
            return answer(sender, candidate == null ? "Команда не найдена или у неё нет владельца-плагина."
                    : "/" + commandName + " → " + candidate.getName());
        }
        Plugin target = plugins().stream().filter(plugin -> plugin.getName().equalsIgnoreCase(args[2]))
                .findFirst().orElse(null);
        if (target == null) { return answer(sender, "Плагин не найден."); }
        switch (action) {
            case "info":
                return answer(sender, status(target) + ". Авторы: " + target.getDescription().getAuthors());
            case "deps":
                return answer(sender, "Требует: " + target.getDescription().getDepend()
                        + "; опционально: " + target.getDescription().getSoftDepend()
                        + "; зависит от него: " + dependents(target, false).stream()
                                .map(Plugin::getName).collect(Collectors.joining(", ")));
            case "usage":
                return answer(sender, "Команды: " + owner.getServer().getCommandMap().getKnownCommands().entrySet().stream()
                        .filter(entry -> commandOwner(entry.getValue()) == target)
                        .map(java.util.Map.Entry::getKey).sorted().collect(Collectors.joining(", ")));
            case "enable":
            case "disable":
            case "restart":
                return change(sender, action, target);
            default:
                return answer(sender, "Для этого действия имя плагина не используется.");
        }
    }

    private boolean change(CommandSender sender, String action, Plugin target) {
        if (changing || target == owner || !allowed.contains(normalize(target.getName()))) {
            return answer(sender, "Операция уже выполняется или плагин защищён списком допуска.");
        }
        boolean willDisable = !"enable".equals(action) && target.isEnabled();
        boolean willEnable = !"disable".equals(action);
        if (willDisable && !dependents(target, true).isEmpty()) {
            return answer(sender, "У плагина есть включённые зависимые плагины.");
        }
        if (willEnable && target.getDescription().getDepend().stream()
                .anyMatch(name -> plugins().stream().noneMatch(p -> p.isEnabled() && p.getName().equalsIgnoreCase(name)))) {
            return answer(sender, "Одна из обязательных зависимостей отключена.");
        }
        changing = true;
        try {
            if (willDisable) { owner.getServer().getPluginManager().disablePlugin(target); }
            if (willEnable && !target.isEnabled()) { owner.getServer().getPluginManager().enablePlugin(target); }
            boolean expected = target.isEnabled() == willEnable;
            owner.getLogger().info("plugin " + action + " " + target.getName() + ": " + status(target));
            return answer(sender, expected ? status(target) : "Операция завершилась ошибкой. " + status(target));
        } catch (RuntimeException failure) {
            owner.getLogger().log(Level.WARNING, "plugin " + action + " " + target.getName(), failure);
            return answer(sender, "Операция завершилась ошибкой. " + status(target));
        } finally {
            changing = false;
        }
    }

    private List<Plugin> plugins() {
        return Arrays.stream(owner.getServer().getPluginManager().getPlugins())
                .sorted(Comparator.comparing(Plugin::getName, String.CASE_INSENSITIVE_ORDER))
                .collect(Collectors.toList());
    }

    private List<Plugin> dependents(Plugin target, boolean enabledOnly) {
        return plugins().stream().filter(plugin -> plugin != target && (!enabledOnly || plugin.isEnabled()))
                .filter(plugin -> references(plugin.getDescription().getDepend(), target)
                        || references(plugin.getDescription().getSoftDepend(), target)).collect(Collectors.toList());
    }

    private static boolean references(List<String> names, Plugin target) {
        return names.stream().anyMatch(target.getName()::equalsIgnoreCase);
    }

    private static Plugin commandOwner(Command command) {
        return command instanceof PluginIdentifiableCommand ? ((PluginIdentifiableCommand) command).getPlugin() : null;
    }

    private static String status(Plugin plugin) {
        return plugin.getName() + " " + plugin.getDescription().getVersion()
                + (plugin.isEnabled() ? " (включён)" : " (отключён)");
    }

    private static boolean canChange(CommandSender sender) {
        return sender instanceof ConsoleCommandSender && sender.hasPermission("gcore.plugin.manage");
    }

    private static String normalize(String value) { return value.toLowerCase(Locale.ROOT); }

    private static boolean answer(CommandSender sender, String text) {
        sender.sendMessage(text);
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission("gcore.plugin.inspect")) { return java.util.Collections.emptyList(); }
        List<String> choices = new java.util.ArrayList<>();
        if (args.length == 1) {
            choices.add("plugin");
        } else if (args.length == 2 && "plugin".equalsIgnoreCase(args[0])) {
            choices.addAll(READ);
            if (canChange(sender)) { choices.addAll(WRITE); }
        } else if (args.length == 3 && "plugin".equalsIgnoreCase(args[0])) {
            String action = normalize(args[1]);
            if (Arrays.asList("info", "deps", "usage").contains(action)) {
                plugins().forEach(plugin -> choices.add(plugin.getName()));
            } else if (canChange(sender) && Arrays.asList("enable", "disable", "restart").contains(action)) {
                plugins().stream().filter(plugin -> plugin != owner && allowed.contains(normalize(plugin.getName())))
                        .forEach(plugin -> choices.add(plugin.getName()));
            }
        }
        String prefix = args.length == 0 ? "" : normalize(args[args.length - 1]);
        return choices.stream().filter(value -> normalize(value).startsWith(prefix)).collect(Collectors.toList());
    }
}
