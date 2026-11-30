// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.config.internal.migration;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import xyz.gortex.gmcplugins.core.config.ConfigNode;
import xyz.gortex.gmcplugins.core.config.ConfigNodeType;
import xyz.gortex.gmcplugins.core.config.MigrationStep;
import xyz.gortex.gmcplugins.core.result.GCoreProblem;
import xyz.gortex.gmcplugins.core.result.GCoreResult;

/** Validates and applies a contiguous, deterministic migration chain. */
public final class MigrationChain {
    public GCoreResult<ConfigNode> migrate(
            ConfigNode source, int targetVersion, List<MigrationStep> migrations) {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(migrations, "migrations");
        if (targetVersion < 1) {
            throw new IllegalArgumentException("targetVersion must be positive");
        }
        Integer sourceVersion = version(source);
        if (sourceVersion == null || sourceVersion.intValue() < 1) {
            return failure("CONFIG_VERSION_INVALID");
        }
        if (sourceVersion.intValue() > targetVersion) {
            return failure("CONFIG_VERSION_NEWER");
        }

        Map<Integer, MigrationStep> bySource = new LinkedHashMap<Integer, MigrationStep>();
        for (MigrationStep migration : migrations) {
            MigrationStep checked = Objects.requireNonNull(migration, "migration");
            if (checked.fromVersion() < 1
                    || checked.toVersion() != checked.fromVersion() + 1
                    || bySource.put(Integer.valueOf(checked.fromVersion()), checked) != null) {
                return failure("CONFIG_MIGRATION_CHAIN");
            }
        }

        ConfigNode current = source;
        for (int currentVersion = sourceVersion.intValue();
                currentVersion < targetVersion;
                currentVersion++) {
            MigrationStep step = bySource.get(Integer.valueOf(currentVersion));
            if (step == null) {
                return failure("CONFIG_MIGRATION_CHAIN");
            }
            GCoreResult<ConfigNode> migrated;
            try {
                migrated = Objects.requireNonNull(step.migrate(current), "migration result");
            } catch (RuntimeException error) {
                return failure("CONFIG_MIGRATION_FAILED");
            }
            if (!migrated.isSuccess()) {
                return migrated;
            }
            current = migrated.value().get();
            Integer actualVersion = version(current);
            if (actualVersion == null || actualVersion.intValue() != step.toVersion()) {
                return failure("CONFIG_MIGRATION_VERSION");
            }
        }
        return GCoreResult.success(current);
    }

    private static Integer version(ConfigNode node) {
        if (node.type() != ConfigNodeType.MAPPING) {
            return null;
        }
        ConfigNode version = node.mapping().get("schema-version");
        if (version == null || version.type() != ConfigNodeType.SCALAR) {
            return null;
        }
        try {
            return Integer.valueOf(version.scalar().get());
        } catch (NumberFormatException error) {
            return null;
        }
    }

    private static GCoreResult<ConfigNode> failure(String code) {
        return GCoreResult.failure(GCoreProblem.of(code, "gcore.error.config.migration"));
    }
}
