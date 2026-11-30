// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import xyz.gortex.gmcplugins.core.command.CommandResult;
import xyz.gortex.gmcplugins.core.config.ReloadResult;

class PhaseTwoVerticalSliceTest {
    @TempDir Path temporaryDirectory;

    @Test
    void invalidReloadKeepsPreviousCrossServiceRevision() throws Exception {
        PhaseTwoHarness harness = PhaseTwoHarness.start(
                temporaryDirectory, fixture("config-valid.yml"), fixture("messages-ru_RU.yml"));
        try {
            long initialRevision = harness.revision();
            assertEquals(5, harness.strength());
            CommandResult before = harness.executeAsAllowedPlayer("alchemy mix speed strength");
            assertEquals(CommandResult.Status.SUCCESS, before.status());
            assertEquals("Смешивание доступно", harness.render(before));
            assertEquals("COMMAND_PERMISSION_DENIED", harness.executeAsDeniedPlayer(
                    "alchemy mix speed strength").problem().get().code());

            harness.replaceConfig(fixture("config-invalid.yml"));
            harness.replaceLocalePack(fixture("messages-ru_RU-changed.yml"));
            ReloadResult reload = harness.reload().join();

            assertFalse(reload.applied());
            assertEquals(initialRevision, harness.revision());
            assertEquals(5, harness.strength());
            assertEquals("Смешивание доступно", harness.render(
                    harness.executeAsAllowedPlayer("alchemy mix speed strength")));

            harness.closeCommandRegistration();
            assertEquals("COMMAND_UNAVAILABLE", harness.executeAsAllowedPlayer(
                    "alchemy mix speed strength").problem().get().code());
        } finally {
            harness.close();
        }
        assertTrue(harness.closed());
    }

    private static String fixture(String name) throws IOException {
        String path = "/fixtures/" + name;
        try (InputStream input = PhaseTwoVerticalSliceTest.class.getResourceAsStream(path)) {
            if (input == null) throw new IOException("Missing fixture: " + path);
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            byte[] buffer = new byte[1024];
            int read;
            while ((read = input.read(buffer)) >= 0) output.write(buffer, 0, read);
            return new String(output.toByteArray(), StandardCharsets.UTF_8);
        }
    }
}
