// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.paper.internal.messaging;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import xyz.gortex.gmcplugins.core.messaging.internal.MessagingSettings;
import xyz.gortex.gmcplugins.core.messaging.spi.PlayerPresence;

/** Messaging wiring of the legacy platform: default file and thread-safe player presence. */
public final class PaperMessaging {
    private PaperMessaging() {
        throw new AssertionError("No instances");
    }

    /**
     * Writes {@code configs/gcore/messaging.yml} on first start; an existing file is kept.
     *
     * @param configs G-Core configuration root
     * @return whether the file was created
     * @throws IOException when the file cannot be written
     */
    public static boolean writeDefaultSettings(Path configs) throws IOException {
        Path file = configs.resolve("gcore").resolve("messaging.yml");
        Files.createDirectories(file.getParent());
        try {
            Files.write(file, MessagingSettings.DEFAULT_YAML.getBytes(StandardCharsets.UTF_8),
                    StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
            return true;
        } catch (FileAlreadyExistsException exists) {
            return false;
        }
    }

    /**
     * Online players of this server. Bukkit's player list must not be read off the main thread,
     * so join and quit events maintain a concurrent copy that messaging threads may query.
     */
    public static final class Presence implements PlayerPresence, Listener {
        private final Set<UUID> online = ConcurrentHashMap.newKeySet();

        /**
         * Seeds the set; call on the main thread, for example after a reload of the plugin.
         *
         * @param players currently online players
         */
        public void seed(Iterable<? extends Player> players) {
            for (Player player : players) {
                online.add(player.getUniqueId());
            }
        }

        @Override
        public boolean isOnline(UUID player) {
            return online.contains(player);
        }

        @EventHandler(priority = EventPriority.LOWEST)
        public void onJoin(PlayerJoinEvent event) {
            joined(event.getPlayer());
        }

        @EventHandler(priority = EventPriority.MONITOR)
        public void onQuit(PlayerQuitEvent event) {
            left(event.getPlayer());
        }

        void joined(Player player) {
            online.add(player.getUniqueId());
        }

        void left(Player player) {
            online.remove(player.getUniqueId());
        }
    }
}
