// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.paper.internal.messaging;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.UUID;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import xyz.gortex.gmcplugins.core.messaging.internal.MessagingSettings;
import xyz.gortex.gmcplugins.core.paper.internal.Fakes;

class PaperMessagingTest {
    @TempDir
    Path directory;

    @Test
    void writesDefaultSettingsOnlyOnce() throws Exception {
        Path configs = directory.resolve("configs");
        assertTrue(PaperMessaging.writeDefaultSettings(configs));
        Path file = configs.resolve("gcore/messaging.yml");
        assertEquals(MessagingSettings.DEFAULT_YAML, new String(Files.readAllBytes(file), StandardCharsets.UTF_8));
        Files.write(file, "custom".getBytes(StandardCharsets.UTF_8));
        assertFalse(PaperMessaging.writeDefaultSettings(configs));
        assertEquals("custom", new String(Files.readAllBytes(file), StandardCharsets.UTF_8));
    }

    @Test
    void presenceFollowsJoinAndQuit() {
        UUID seeded = UUID.randomUUID();
        UUID joining = UUID.randomUUID();
        PaperMessaging.Presence presence = new PaperMessaging.Presence();
        presence.seed(Collections.singletonList(player(seeded)));
        assertTrue(presence.isOnline(seeded));
        assertFalse(presence.isOnline(joining));

        Player player = player(joining);
        presence.joined(player);
        assertTrue(presence.isOnline(joining));
        presence.left(player);
        assertFalse(presence.isOnline(joining));
    }

    private static Player player(UUID id) {
        return Fakes.of(Player.class).returning("getUniqueId", id).build();
    }
}
