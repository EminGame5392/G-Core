// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.paper.internal.scheduler;

import java.util.Objects;
import java.util.UUID;
import org.bukkit.Server;

/**
 * Presence checks that respect Bukkit thread rules. World and arbitrary entity lookups
 * are only made on the server thread. Off-thread, only the online-player lookup is used,
 * and other targets are accepted; their task still runs on the server thread.
 */
public final class BukkitTargetPresence implements TargetPresence {
    private final Server server;

    public BukkitTargetPresence(Server server) {
        this.server = Objects.requireNonNull(server, "server");
    }

    @Override
    public boolean worldLoaded(UUID worldId) {
        return !server.isPrimaryThread() || server.getWorld(worldId) != null;
    }

    @Override
    public boolean entityPresent(UUID entityId) {
        if (server.getPlayer(entityId) != null) return true;
        return !server.isPrimaryThread() || server.getEntity(entityId) != null;
    }
}
