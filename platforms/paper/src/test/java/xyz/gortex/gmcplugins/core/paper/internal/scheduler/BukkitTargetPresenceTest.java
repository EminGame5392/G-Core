// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only
// gortex | https://g-world.fun

package xyz.gortex.gmcplugins.core.paper.internal.scheduler;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import org.bukkit.Server;
import org.junit.jupiter.api.Test;

class BukkitTargetPresenceTest {
    @Test
    void onlyReadsBukkitTargetsOnTheServerThread() {
        UUID target = UUID.randomUUID();
        AtomicBoolean mainThread = new AtomicBoolean();
        List<String> lookups = new ArrayList<>();
        Server server = (Server) Proxy.newProxyInstance(Server.class.getClassLoader(),
                new Class<?>[] {Server.class}, (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "isPrimaryThread":
                            return mainThread.get();
                        case "getPlayer":
                        case "getEntity":
                        case "getWorld":
                            lookups.add(method.getName());
                            return null;
                        default:
                            throw new AssertionError(method);
                    }
                });
        BukkitTargetPresence presence = new BukkitTargetPresence(server);
        assertTrue(presence.entityPresent(target));
        assertTrue(presence.worldLoaded(target));
        assertTrue(lookups.isEmpty());

        mainThread.set(true);
        assertFalse(presence.entityPresent(target));
        assertFalse(presence.worldLoaded(target));
        assertEquals(Arrays.asList("getPlayer", "getEntity", "getWorld"), lookups);
    }
}
