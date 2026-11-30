// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.paper.internal.permission;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.UUID;
import org.bukkit.Server;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;
import xyz.gortex.gmcplugins.core.paper.internal.Fakes;
import xyz.gortex.gmcplugins.core.permission.PermissionContexts;
import xyz.gortex.gmcplugins.core.permission.PermissionProviderTier;
import xyz.gortex.gmcplugins.core.permission.PermissionRequest;
import xyz.gortex.gmcplugins.core.permission.PermissionSubject;
import xyz.gortex.gmcplugins.core.permission.PermissionSubjectType;
import xyz.gortex.gmcplugins.core.permission.PermissionValue;

class BukkitPermissionProviderTest {
    private final UUID online = UUID.randomUUID();
    private final UUID offline = UUID.randomUUID();
    private final UUID gone = UUID.randomUUID();

    private final Player onlinePlayer = Fakes.of(Player.class).returning("isOnline", true)
            .on("hasPermission", args -> "g-test.allowed".equals(args[0])).build();
    private final Player offlinePlayer = Fakes.of(Player.class).returning("isOnline", false)
            .returning("hasPermission", true).build();
    private final ConsoleCommandSender console = Fakes.of(ConsoleCommandSender.class)
            .returning("hasPermission", true).build();
    private final Server server = Fakes.of(Server.class)
            .on("getPlayer", args -> args[0].equals(online) ? onlinePlayer
                    : args[0].equals(offline) ? offlinePlayer : null)
            .returning("getConsoleSender", console)
            .build();
    private final BukkitPermissionProvider provider = new BukkitPermissionProvider(server);

    @Test
    void onlinePlayersAndConsoleUseBukkitPermissions() {
        assertEquals("bukkit", provider.id());
        assertEquals(PermissionProviderTier.PLATFORM, provider.tier());
        assertEquals(PermissionValue.ALLOW, check(PermissionSubjectType.PLAYER, online, "g-test.allowed"));
        assertEquals(PermissionValue.DENY, check(PermissionSubjectType.PLAYER, online, "g-test.other"));
        assertEquals(PermissionValue.ALLOW, check(PermissionSubjectType.CONSOLE, null, "g-test.any"));
    }

    @Test
    void offlineMissingAndSystemSubjectsStayUndefined() {
        assertEquals(PermissionValue.UNDEFINED, check(PermissionSubjectType.PLAYER, offline, "g-test.allowed"));
        assertEquals(PermissionValue.UNDEFINED, check(PermissionSubjectType.PLAYER, gone, "g-test.allowed"));
        assertEquals(PermissionValue.UNDEFINED, check(PermissionSubjectType.PLAYER, null, "g-test.allowed"));
        assertEquals(PermissionValue.UNDEFINED, check(PermissionSubjectType.SYSTEM, null, "g-test.allowed"));
    }

    private PermissionValue check(PermissionSubjectType type, UUID id, String node) {
        return provider.check(PermissionRequest.of(PermissionSubject.of(type, "subject", id), node,
                PermissionContexts.empty())).value();
    }
}
