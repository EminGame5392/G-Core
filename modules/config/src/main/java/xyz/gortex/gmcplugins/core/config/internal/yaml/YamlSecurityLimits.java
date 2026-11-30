// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.config.internal.yaml;

/** Immutable limits applied before and during YAML composition. */
public final class YamlSecurityLimits {
    private static final YamlSecurityLimits DEFAULTS =
            new YamlSecurityLimits(4 * 1024 * 1024, 64, 50, 100_000, 1024 * 1024);

    private final int maxFileBytes;
    private final int maxDepth;
    private final int maxAliases;
    private final int maxNodes;
    private final int maxScalarCharacters;

    private YamlSecurityLimits(
            int maxFileBytes,
            int maxDepth,
            int maxAliases,
            int maxNodes,
            int maxScalarCharacters) {
        this.maxFileBytes = positive(maxFileBytes, "maxFileBytes");
        this.maxDepth = positive(maxDepth, "maxDepth");
        if (maxAliases < 0) {
            throw new IllegalArgumentException("maxAliases must not be negative");
        }
        this.maxAliases = maxAliases;
        this.maxNodes = positive(maxNodes, "maxNodes");
        this.maxScalarCharacters = positive(maxScalarCharacters, "maxScalarCharacters");
    }

    public static YamlSecurityLimits defaults() {
        return DEFAULTS;
    }

    public static YamlSecurityLimits of(
            int maxFileBytes,
            int maxDepth,
            int maxAliases,
            int maxNodes,
            int maxScalarCharacters) {
        return new YamlSecurityLimits(
                maxFileBytes, maxDepth, maxAliases, maxNodes, maxScalarCharacters);
    }

    public int maxFileBytes() {
        return maxFileBytes;
    }

    public int maxDepth() {
        return maxDepth;
    }

    public int maxAliases() {
        return maxAliases;
    }

    public int maxNodes() {
        return maxNodes;
    }

    public int maxScalarCharacters() {
        return maxScalarCharacters;
    }

    private static int positive(int value, String field) {
        if (value < 1) {
            throw new IllegalArgumentException(field + " must be positive");
        }
        return value;
    }
}
