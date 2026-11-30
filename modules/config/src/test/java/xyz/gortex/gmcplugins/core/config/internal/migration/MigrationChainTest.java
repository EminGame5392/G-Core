// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.config.internal.migration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import xyz.gortex.gmcplugins.core.config.ConfigNode;
import xyz.gortex.gmcplugins.core.config.ConfigNodes;
import xyz.gortex.gmcplugins.core.config.MigrationStep;
import xyz.gortex.gmcplugins.core.result.GCoreResult;

class MigrationChainTest {
    @Test
    void appliesEveryVersionEdgeInOrder() {
        MigrationChain chain = new MigrationChain();
        ConfigNode source = config(1, "old");
        MigrationStep first = step(1, 2, "middle");
        MigrationStep second = step(2, 3, "new");

        GCoreResult<ConfigNode> result = chain.migrate(source, 3, Arrays.asList(first, second));

        assertTrue(result.isSuccess());
        assertEquals("3", result.value().get().mapping().get("schema-version").scalar().get());
        assertEquals("new", result.value().get().mapping().get("value").scalar().get());
    }

    @Test
    void rejectsMissingEdgeDowngradeAndWrongOutputVersion() {
        MigrationChain chain = new MigrationChain();

        assertCode("CONFIG_MIGRATION_CHAIN", chain.migrate(
                config(1, "old"), 3, Arrays.asList(step(1, 2, "middle"))));
        assertCode("CONFIG_VERSION_NEWER", chain.migrate(
                config(3, "new"), 2, java.util.Collections.<MigrationStep>emptyList()));
        assertCode("CONFIG_MIGRATION_VERSION", chain.migrate(
                config(1, "old"), 2, Arrays.asList(new MigrationStep() {
                    @Override
                    public int fromVersion() {
                        return 1;
                    }

                    @Override
                    public int toVersion() {
                        return 2;
                    }

                    @Override
                    public GCoreResult<ConfigNode> migrate(ConfigNode source) {
                        return GCoreResult.success(config(1, "unchanged"));
                    }
                })));
    }

    @Test
    void returnsMigrationProblemWithoutContinuing() {
        MigrationStep failed = new MigrationStep() {
            @Override
            public int fromVersion() {
                return 1;
            }

            @Override
            public int toVersion() {
                return 2;
            }

            @Override
            public GCoreResult<ConfigNode> migrate(ConfigNode source) {
                return GCoreResult.failure(
                        xyz.gortex.gmcplugins.core.result.GCoreProblem.of(
                                "CUSTOM_MIGRATION_FAILED", "plugin.error.migration"));
            }
        };

        assertCode("CUSTOM_MIGRATION_FAILED", new MigrationChain().migrate(
                config(1, "old"), 2, Arrays.asList(failed)));
    }

    private static MigrationStep step(int from, int to, String value) {
        return new MigrationStep() {
            @Override
            public int fromVersion() {
                return from;
            }

            @Override
            public int toVersion() {
                return to;
            }

            @Override
            public GCoreResult<ConfigNode> migrate(ConfigNode source) {
                return GCoreResult.success(config(to, value));
            }
        };
    }

    private static ConfigNode config(int version, String value) {
        Map<String, ConfigNode> values = new LinkedHashMap<String, ConfigNode>();
        values.put("schema-version", ConfigNodes.scalar(String.valueOf(version)));
        values.put("value", ConfigNodes.scalar(value));
        return ConfigNodes.mapping(values);
    }

    private static void assertCode(String code, GCoreResult<ConfigNode> result) {
        assertFalse(result.isSuccess());
        assertEquals(code, result.problem().get().code());
    }
}
