// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.paper.internal.command;

import org.bukkit.command.BlockCommandSender;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.command.RemoteConsoleCommandSender;
import org.bukkit.entity.Player;
import xyz.gortex.gmcplugins.core.command.CommandSubject;
import xyz.gortex.gmcplugins.core.command.CommandSubjectType;
import xyz.gortex.gmcplugins.core.localization.LocaleContext;
import xyz.gortex.gmcplugins.core.paper.internal.text.Locales;

/** Maps Bukkit senders to platform-neutral command subjects. */
public final class Senders {
    private Senders() {
        throw new AssertionError("No instances");
    }

    public static CommandSubject subject(CommandSender sender) {
        String name = sender.getName() == null || sender.getName().trim().isEmpty()
                ? "unknown" : sender.getName();
        if (sender instanceof Player) {
            return CommandSubject.of(CommandSubjectType.PLAYER, name, ((Player) sender).getUniqueId());
        }
        if (sender instanceof ConsoleCommandSender) {
            return CommandSubject.of(CommandSubjectType.CONSOLE, name, null);
        }
        if (sender instanceof RemoteConsoleCommandSender) {
            return CommandSubject.of(CommandSubjectType.REMOTE_CONSOLE, name, null);
        }
        if (sender instanceof BlockCommandSender) {
            return CommandSubject.of(CommandSubjectType.COMMAND_BLOCK, name, null);
        }
        return CommandSubject.of(CommandSubjectType.OTHER, name, null);
    }

    public static LocaleContext locale(CommandSender sender) {
        return sender instanceof Player
                ? Locales.forClient(((Player) sender).getLocale())
                : Locales.server();
    }
}
