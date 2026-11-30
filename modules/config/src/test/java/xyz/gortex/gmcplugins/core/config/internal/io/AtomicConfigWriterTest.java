// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.config.internal.io;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import xyz.gortex.gmcplugins.core.result.GCoreResult;

class AtomicConfigWriterTest {
    @TempDir Path directory;

    @Test
    void atomicallyReplacesTargetAndKeepsBackup() throws Exception {
        Path target = directory.resolve("config.yml");
        Files.write(target, bytes("schema-version: 1\n"));

        GCoreResult<Path> result = new AtomicConfigWriter().write(
                target, bytes("schema-version: 2\n"), 2);

        assertTrue(result.isSuccess());
        assertEquals("schema-version: 2\n", read(target));
        assertEquals("schema-version: 1\n", read(directory.resolve("config.yml.bak")));
    }

    @Test
    void unsupportedAtomicMovePreservesTargetAndLeavesCandidate() throws Exception {
        Path target = directory.resolve("config.yml");
        Files.write(target, bytes("schema-version: 1\n"));
        AtomicConfigWriter writer = new AtomicConfigWriter((source, destination) -> {
            throw new AtomicMoveNotSupportedException(
                    source.toString(), destination.toString(), "test filesystem");
        });

        GCoreResult<Path> result = writer.write(
                target, bytes("schema-version: 2\n"), 2);

        assertFalse(result.isSuccess());
        assertEquals("CONFIG_ATOMIC_MOVE_UNAVAILABLE", result.problem().get().code());
        assertEquals("schema-version: 1\n", read(target));
        assertEquals(
                "schema-version: 2\n",
                read(directory.resolve("config.migrated-v2.yml")));
    }

    private static byte[] bytes(String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }

    private static String read(Path path) throws Exception {
        return new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
    }
}
