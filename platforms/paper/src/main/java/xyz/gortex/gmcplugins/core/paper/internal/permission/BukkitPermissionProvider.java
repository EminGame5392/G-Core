// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.paper.internal.permission;

import java.util.Objects;
import java.util.UUID;
import org.bukkit.Server;
import org.bukkit.entity.Player;
import org.bukkit.permissions.Permissible;
import xyz.gortex.gmcplugins.core.permission.PermissionDecision;
import xyz.gortex.gmcplugins.core.permission.PermissionProvider;
import xyz.gortex.gmcplugins.core.permission.PermissionProviderTier;
import xyz.gortex.gmcplugins.core.permission.PermissionRequest;

/**
 * Standard platform provider over {@link Permissible#hasPermission(String)}. Permission
 * plugins such as LuckPerms inject their permissible, so this provider sees their data.
 * Offline players and unknown subjects stay {@code UNDEFINED} and end in the safe default deny.
 */
public final class BukkitPermissionProvider implements PermissionProvider {
    public static final String ID = "bukkit";
    private final Server server;

    public BukkitPermissionProvider(Server server) {
        this.server = Objects.requireNonNull(server, "server");
    }

    @Override public String id() { return ID; }

    @Override public PermissionProviderTier tier() { return PermissionProviderTier.PLATFORM; }

    @Override
    public PermissionDecision check(PermissionRequest request) {
        Permissible permissible = permissible(request);
        if (permissible == null) return PermissionDecision.undefined(ID);
        return permissible.hasPermission(request.node())
                ? PermissionDecision.allow(ID)
                : PermissionDecision.deny(ID);
    }

    private Permissible permissible(PermissionRequest request) {
        switch (request.subject().type()) {
            case PLAYER:
                UUID id = request.subject().uniqueId().orElse(null);
                if (id == null) return null;
                Player player = server.getPlayer(id);
                return player == null || !player.isOnline() ? null : player;
            case CONSOLE:
                return server.getConsoleSender();
            default:
                return null;
        }
    }
}
