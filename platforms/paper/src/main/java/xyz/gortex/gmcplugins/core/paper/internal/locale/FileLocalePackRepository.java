// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.paper.internal.locale;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import xyz.gortex.gmcplugins.core.localization.internal.LocalePackId;
import xyz.gortex.gmcplugins.core.localization.internal.LocalePackRepository;

/**
 * Locale packs from {@code <data folder>/locales/<namespace>/<ll_CC>.yml}, layered over
 * packs bundled in the G-Core JAR. A file overrides the bundled pack with the same id.
 * Reading happens during reload preparation, which runs off the server thread.
 */
public final class FileLocalePackRepository implements LocalePackRepository {
    public static final int MAX_PACK_BYTES = 256 * 1024;
    public static final int MAX_PACKS = 512;
    private static final Pattern NAMESPACE = Pattern.compile("[a-z0-9][a-z0-9._-]{0,63}");
    private static final Pattern FILE = Pattern.compile("([a-z]{2}_[A-Z]{2})\\.yml");

    private final Path root;
    private final Map<LocalePackId, byte[]> bundled;

    public FileLocalePackRepository(Path root, Map<LocalePackId, byte[]> bundled) {
        this.root = Objects.requireNonNull(root, "root");
        this.bundled = Collections.unmodifiableMap(
                new LinkedHashMap<LocalePackId, byte[]>(Objects.requireNonNull(bundled, "bundled")));
    }

    /**
     * Reads bundled packs from class-path resources {@code locales/<namespace>/<locale>.yml}.
     *
     * @param ids pack ids in {@code namespace/locale} form
     */
    public static Map<LocalePackId, byte[]> bundled(ClassLoader loader, String... ids) {
        Map<LocalePackId, byte[]> packs = new LinkedHashMap<LocalePackId, byte[]>();
        for (String id : ids) {
            String[] parts = id.split("/", 2);
            String resource = "locales/" + parts[0] + "/" + parts[1] + ".yml";
            try (InputStream input = loader.getResourceAsStream(resource)) {
                if (input == null) throw new IllegalStateException("Missing bundled locale pack " + resource);
                packs.put(LocalePackId.of(parts[0], parts[1]), readBounded(input));
            } catch (IOException error) {
                throw new UncheckedIOException(error);
            }
        }
        return packs;
    }

    @Override
    public Map<LocalePackId, byte[]> load() {
        Map<LocalePackId, byte[]> packs = new LinkedHashMap<LocalePackId, byte[]>(bundled);
        if (!Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)) return packs;
        try {
            for (Path namespaceDirectory : sorted(root)) {
                String namespace = namespaceDirectory.getFileName().toString();
                if (!NAMESPACE.matcher(namespace).matches()
                        || !Files.isDirectory(namespaceDirectory, LinkOption.NOFOLLOW_LINKS)) {
                    continue;
                }
                for (Path file : sorted(namespaceDirectory)) {
                    Matcher matcher = FILE.matcher(file.getFileName().toString());
                    if (!matcher.matches() || !Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
                        continue;
                    }
                    if (packs.size() >= MAX_PACKS) {
                        throw new IllegalStateException("Too many locale packs in " + root);
                    }
                    if (Files.size(file) > MAX_PACK_BYTES) {
                        throw new IllegalStateException("Locale pack is too large: " + file);
                    }
                    try (InputStream input = Files.newInputStream(file)) {
                        packs.put(LocalePackId.of(namespace, matcher.group(1)), readBounded(input));
                    }
                }
            }
        } catch (IOException error) {
            throw new UncheckedIOException(error);
        }
        return packs;
    }

    private static List<Path> sorted(Path directory) throws IOException {
        List<Path> entries = new ArrayList<Path>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(directory)) {
            for (Path entry : stream) entries.add(entry);
        }
        Collections.sort(entries);
        return entries;
    }

    private static byte[] readBounded(InputStream input) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int read;
        while ((read = input.read(buffer)) >= 0) {
            output.write(buffer, 0, read);
            if (output.size() > MAX_PACK_BYTES) throw new IllegalStateException("Locale pack is too large");
        }
        return output.toByteArray();
    }
}
