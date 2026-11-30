// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.paper.internal.scheduler;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;
import java.util.concurrent.RejectedExecutionException;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.IllegalPluginAccessException;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitScheduler;
import org.bukkit.scheduler.BukkitTask;
import org.junit.jupiter.api.Test;
import xyz.gortex.gmcplugins.core.paper.internal.Fakes;

class BukkitGlueTest {
    private final Plugin plugin = Fakes.of(Plugin.class).build();

    @Test
    void mainThreadUsesPluginSchedulerAndCancelsTasks() {
        BukkitTask task = Fakes.of(BukkitTask.class).build();
        BukkitScheduler scheduler = Fakes.of(BukkitScheduler.class)
                .returning("runTask", task).returning("runTaskLater", task).returning("runTaskTimer", task)
                .build();
        Server server = Fakes.of(Server.class).returning("getScheduler", scheduler)
                .returning("isPrimaryThread", true).build();
        BukkitMainThread main = new BukkitMainThread(server, plugin);
        Runnable work = () -> { };

        assertTrue(main.isPrimaryThread());
        main.runLater(work, 0L).cancel();
        main.runLater(work, 3L);
        main.runRepeating(work, -1L, 5L);

        assertEquals(1, Fakes.calls(scheduler, "runTask").size());
        assertEquals(Long.valueOf(3L), Fakes.calls(scheduler, "runTaskLater").get(0).arg(2));
        Fakes.Call timer = Fakes.calls(scheduler, "runTaskTimer").get(0);
        assertEquals(Long.valueOf(0L), timer.arg(2));
        assertEquals(Long.valueOf(5L), timer.arg(3));
        assertEquals(1, Fakes.calls(task, "cancel").size());
    }

    @Test
    void disabledPluginMapsToRejectedExecution() {
        BukkitScheduler scheduler = Fakes.of(BukkitScheduler.class)
                .on("runTask", args -> { throw new IllegalPluginAccessException("disabled"); })
                .on("runTaskLater", args -> { throw new IllegalPluginAccessException("disabled"); })
                .on("runTaskTimer", args -> { throw new IllegalPluginAccessException("disabled"); })
                .build();
        BukkitMainThread main = new BukkitMainThread(
                Fakes.of(Server.class).returning("getScheduler", scheduler).build(), plugin);
        assertThrows(RejectedExecutionException.class, () -> main.runLater(() -> { }, 0L));
        assertThrows(RejectedExecutionException.class, () -> main.runLater(() -> { }, 2L));
        assertThrows(RejectedExecutionException.class, () -> main.runRepeating(() -> { }, 0L, 1L));
    }

    @Test
    void presenceLooksUpWorldsAndEntitiesOnlyOnTheServerThread() {
        UUID player = UUID.randomUUID();
        UUID entity = UUID.randomUUID();
        UUID world = UUID.randomUUID();
        boolean[] primary = {true};
        Server server = Fakes.of(Server.class)
                .on("isPrimaryThread", args -> primary[0])
                .on("getPlayer", args -> player.equals(args[0]) ? Fakes.of(Player.class).build() : null)
                .on("getEntity", args -> entity.equals(args[0]) ? Fakes.of(Entity.class).build() : null)
                .on("getWorld", args -> world.equals(args[0]) ? Fakes.of(World.class).build() : null)
                .build();
        BukkitTargetPresence presence = new BukkitTargetPresence(server);

        assertTrue(presence.entityPresent(player));
        assertTrue(presence.entityPresent(entity));
        assertFalse(presence.entityPresent(UUID.randomUUID()));
        assertTrue(presence.worldLoaded(world));
        assertFalse(presence.worldLoaded(UUID.randomUUID()));

        primary[0] = false;
        int lookups = Fakes.calls(server, "getEntity").size() + Fakes.calls(server, "getWorld").size();
        assertTrue(presence.entityPresent(UUID.randomUUID()));
        assertTrue(presence.worldLoaded(UUID.randomUUID()));
        assertEquals(lookups, Fakes.calls(server, "getEntity").size() + Fakes.calls(server, "getWorld").size());
    }
}
