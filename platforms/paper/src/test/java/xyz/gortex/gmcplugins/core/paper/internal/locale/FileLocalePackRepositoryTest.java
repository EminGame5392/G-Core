// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.paper.internal.locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import xyz.gortex.gmcplugins.core.localization.internal.LocalePackId;

class FileLocalePackRepositoryTest {
    private static final LocalePackId CORE_RU = LocalePackId.of("g-core", "ru_RU");

    @TempDir
    Path root;

    @Test
    void bundledPackIsReadFromTheClassPath() {
        Map<LocalePackId, byte[]> bundled =
                FileLocalePackRepository.bundled(getClass().getClassLoader(), "g-core/ru_RU");
        String yaml = new String(bundled.get(CORE_RU), StandardCharsets.UTF_8);
        assertTrue(yaml.contains("gcore.error.command.permission-denied"));
        assertThrows(IllegalStateException.class,
                () -> FileLocalePackRepository.bundled(getClass().getClassLoader(), "g-core/en_US"));
    }

    @Test
    void missingDirectoryYieldsBundledPacks() {
        FileLocalePackRepository repository = new FileLocalePackRepository(root.resolve("absent"),
                Collections.singletonMap(CORE_RU, bytes("a: b")));
        assertEquals(Collections.singleton(CORE_RU), repository.load().keySet());
    }

    @Test
    void filesOverrideBundledPacksAndInvalidEntriesAreSkipped() throws IOException {
        write("g-core/ru_RU.yml", "override: yes");
        write("g-alchemist/en_US.yml", "en: yes");
        write("g-alchemist/notes.txt", "ignored");
        write("g-alchemist/ru_ru.yml", "ignored");
        write("Bad Namespace/ru_RU.yml", "ignored");
        Files.createDirectories(root.resolve("g-alchemist/de_DE.yml"));
        Files.write(root.resolve("loose.yml"), bytes("ignored"));

        Map<LocalePackId, byte[]> packs = new FileLocalePackRepository(root,
                Collections.singletonMap(CORE_RU, bytes("bundled: yes"))).load();

        assertEquals(Arrays.asList(CORE_RU, LocalePackId.of("g-alchemist", "en_US")),
                new java.util.ArrayList<LocalePackId>(packs.keySet()));
        assertEquals("override: yes", new String(packs.get(CORE_RU), StandardCharsets.UTF_8));
    }

    @Test
    void oversizedPackIsRejected() throws IOException {
        byte[] large = new byte[FileLocalePackRepository.MAX_PACK_BYTES + 1];
        Arrays.fill(large, (byte) 'a');
        Files.createDirectories(root.resolve("g-core"));
        Files.write(root.resolve("g-core/en_US.yml"), large);
        assertThrows(IllegalStateException.class,
                () -> new FileLocalePackRepository(root, Collections.<LocalePackId, byte[]>emptyMap()).load());
    }

    @Test
    void packCountIsBounded() throws IOException {
        Map<LocalePackId, byte[]> bundled = new LinkedHashMap<LocalePackId, byte[]>();
        for (int index = 0; index < FileLocalePackRepository.MAX_PACKS; index++) {
            bundled.put(LocalePackId.of("ns" + index, "ru_RU"), bytes("a: b"));
        }
        write("extra/ru_RU.yml", "a: b");
        assertThrows(IllegalStateException.class, () -> new FileLocalePackRepository(root, bundled).load());
    }

    private void write(String relative, String content) throws IOException {
        Path file = root.resolve(relative);
        Files.createDirectories(file.getParent());
        Files.write(file, bytes(content));
    }

    private static byte[] bytes(String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }
}
