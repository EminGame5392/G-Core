// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.paper.internal.scheduler;

import java.util.Objects;
import java.util.concurrent.RejectedExecutionException;
import org.bukkit.Server;
import org.bukkit.plugin.IllegalPluginAccessException;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

/** {@link MainThread} over the Bukkit scheduler of the G-Core plugin. */
public final class BukkitMainThread implements MainThread {
    private final Server server;
    private final Plugin plugin;

    public BukkitMainThread(Server server, Plugin plugin) {
        this.server = Objects.requireNonNull(server, "server");
        this.plugin = Objects.requireNonNull(plugin, "plugin");
    }

    @Override
    public boolean isPrimaryThread() {
        return server.isPrimaryThread();
    }

    @Override
    public Cancellation runLater(Runnable task, long delayTicks) {
        try {
            BukkitTask scheduled = delayTicks <= 0L
                    ? server.getScheduler().runTask(plugin, task)
                    : server.getScheduler().runTaskLater(plugin, task, delayTicks);
            return scheduled::cancel;
        } catch (IllegalPluginAccessException disabled) {
            throw new RejectedExecutionException("G-Core plugin is disabled", disabled);
        }
    }

    @Override
    public Cancellation runRepeating(Runnable task, long delayTicks, long periodTicks) {
        try {
            BukkitTask scheduled = server.getScheduler()
                    .runTaskTimer(plugin, task, Math.max(0L, delayTicks), periodTicks);
            return scheduled::cancel;
        } catch (IllegalPluginAccessException disabled) {
            throw new RejectedExecutionException("G-Core plugin is disabled", disabled);
        }
    }
}
