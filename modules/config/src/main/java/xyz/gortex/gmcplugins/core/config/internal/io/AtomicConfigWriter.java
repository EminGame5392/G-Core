// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.config.internal.io;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Collections;
import java.util.Objects;
import java.util.UUID;
import xyz.gortex.gmcplugins.core.result.GCoreProblem;
import xyz.gortex.gmcplugins.core.result.GCoreResult;

/** Writes a sibling candidate, fsyncs it, and publishes only through atomic move. */
public final class AtomicConfigWriter {
    private static final boolean DIRECTORY_SYNC_SUPPORTED = !System.getProperty("os.name", "")
            .toLowerCase(java.util.Locale.ROOT).startsWith("windows");

    private final AtomicMove move;

    public AtomicConfigWriter() {
        this((source, target) -> Files.move(
                source,
                target,
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING));
    }

    AtomicConfigWriter(AtomicMove move) {
        this.move = Objects.requireNonNull(move, "move");
    }

    public GCoreResult<Path> write(Path target, byte[] content, int schemaVersion) {
        Path checkedTarget = Objects.requireNonNull(target, "target").toAbsolutePath().normalize();
        byte[] checkedContent = Objects.requireNonNull(content, "content").clone();
        if (schemaVersion < 1) {
            throw new IllegalArgumentException("schemaVersion must be positive");
        }
        Path parent = checkedTarget.getParent();
        if (parent == null) {
            return failure("CONFIG_WRITE", null);
        }
        Path temporary = parent.resolve(
                "." + checkedTarget.getFileName() + ".tmp-" + UUID.randomUUID());
        try {
            Files.createDirectories(parent);
            writeAndForce(temporary, checkedContent);
            if (Files.exists(checkedTarget)) {
                Path backup = parent.resolve(checkedTarget.getFileName() + ".bak");
                Files.copy(checkedTarget, backup, StandardCopyOption.REPLACE_EXISTING);
                forceFile(backup);
            }
            try {
                move.replace(temporary, checkedTarget);
            } catch (AtomicMoveNotSupportedException unsupported) {
                Path migrated = migratedPath(checkedTarget, schemaVersion);
                Files.move(temporary, migrated, StandardCopyOption.REPLACE_EXISTING);
                forceFile(migrated);
                forceDirectory(parent);
                return failure("CONFIG_ATOMIC_MOVE_UNAVAILABLE", migrated.getFileName().toString());
            }
            forceDirectory(parent);
            return GCoreResult.success(checkedTarget);
        } catch (IOException error) {
            deleteQuietly(temporary);
            return failure("CONFIG_WRITE", null);
        }
    }

    private static void writeAndForce(Path path, byte[] content) throws IOException {
        try (FileChannel channel = FileChannel.open(
                path,
                StandardOpenOption.CREATE_NEW,
                StandardOpenOption.WRITE)) {
            ByteBuffer buffer = ByteBuffer.wrap(content);
            while (buffer.hasRemaining()) {
                channel.write(buffer);
            }
            channel.force(true);
        }
    }

    private static void forceFile(Path path) throws IOException {
        try (FileChannel channel = FileChannel.open(path, StandardOpenOption.WRITE)) {
            channel.force(true);
        }
    }

    private static void forceDirectory(Path directory) throws IOException {
        if (!DIRECTORY_SYNC_SUPPORTED) return;
        try (FileChannel channel = FileChannel.open(directory, StandardOpenOption.READ)) {
            channel.force(true);
        }
    }

    private static Path migratedPath(Path target, int version) {
        String name = target.getFileName().toString();
        String stem = name.endsWith(".yml") ? name.substring(0, name.length() - 4) : name;
        return target.getParent().resolve(stem + ".migrated-v" + version + ".yml");
    }

    private static GCoreResult<Path> failure(String code, String candidate) {
        GCoreProblem problem = GCoreProblem.of(code, "gcore.error.config.write");
        if (candidate != null) {
            problem = problem.withContext(Collections.singletonMap("candidate", candidate));
        }
        return GCoreResult.failure(problem);
    }

    private static void deleteQuietly(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException ignored) {
        }
    }

    interface AtomicMove {
        void replace(Path source, Path target) throws IOException;
    }
}
