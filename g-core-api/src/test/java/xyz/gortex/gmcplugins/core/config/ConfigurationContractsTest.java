// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.config;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;
import xyz.gortex.gmcplugins.core.result.GCoreProblem;
import xyz.gortex.gmcplugins.core.result.GCoreResult;

class ConfigurationContractsTest {
    private final ConfigurationSchema<String> schema = new ConfigurationSchema<String>() {
        private final ConfigCodec<String> codec = new ConfigCodec<String>() {
            @Override
            public GCoreResult<String> decode(ConfigNode node) {
                return GCoreResult.success(node.scalar().get());
            }

            @Override
            public ConfigNode encode(String value) {
                return null;
            }
        };

        @Override
        public ConfigCodec<String> codec() {
            return codec;
        }

        @Override
        public ConfigValidation validate(String value) {
            return ConfigValidation.valid();
        }
    };

    @Test
    void definitionCopiesMigrationsAndKeepsStableIdentity() {
        MigrationStep migration = new MigrationStep() {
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
                return GCoreResult.success(source);
            }
        };
        List<MigrationStep> migrations = new ArrayList<MigrationStep>();
        migrations.add(migration);

        ConfigurationDefinition<String> definition =
                ConfigurationDefinition.of("g-rtp", "main", 2, schema)
                        .withMigrations(migrations)
                        .withUnknownKeyPolicy(UnknownKeyPolicy.WARN);
        migrations.clear();

        assertEquals("g-rtp", definition.pluginId());
        assertEquals("main", definition.name());
        assertEquals(2, definition.version());
        assertSame(schema, definition.schema());
        assertSame(migration, definition.migrations().get(0));
        assertEquals(UnknownKeyPolicy.WARN, definition.unknownKeyPolicy());
        assertThrows(UnsupportedOperationException.class, () -> definition.migrations().clear());
    }

    @Test
    void definitionRejectsInvalidInput() {
        assertThrows(
                IllegalArgumentException.class,
                () -> ConfigurationDefinition.of("G-RTP", "main", 1, schema));
        assertThrows(
                IllegalArgumentException.class,
                () -> ConfigurationDefinition.of("g-rtp", "main", 0, schema));
        assertThrows(
                NullPointerException.class,
                () -> ConfigurationDefinition.of("g-rtp", "main", 1, null));
        assertThrows(
                NullPointerException.class,
                () -> ConfigurationDefinition.of("g-rtp", "main", 1, schema)
                        .withUnknownKeyPolicy(null));
        List<MigrationStep> invalid = new ArrayList<MigrationStep>();
        invalid.add(null);
        assertThrows(
                NullPointerException.class,
                () -> ConfigurationDefinition.of("g-rtp", "main", 1, schema)
                        .withMigrations(invalid));
    }

    @Test
    void validationIsImmutableAndRequiresAProblemWhenInvalid() {
        GCoreProblem problem = GCoreProblem.of("INVALID_PORT", "gcore.error.invalid-port");
        List<GCoreProblem> problems = new ArrayList<GCoreProblem>();
        problems.add(problem);
        ConfigValidation invalid = ConfigValidation.invalid(problems);
        problems.clear();

        assertFalse(invalid.isValid());
        assertSame(problem, invalid.problems().get(0));
        assertTrue(invalid.warnings().isEmpty());
        assertThrows(UnsupportedOperationException.class, () -> invalid.problems().clear());
        assertTrue(ConfigValidation.valid().isValid());
        assertTrue(ConfigValidation.validWithWarnings(
                Collections.singletonList(problem)).isValid());
        assertThrows(
                IllegalArgumentException.class,
                () -> ConfigValidation.invalid(Collections.<GCoreProblem>emptyList()));
    }

    @Test
    void snapshotsAndReloadResultsEnforceMonotonicRevisions() {
        ConfigurationSnapshot<String> snapshot = ConfigurationSnapshot.of("ready", 4, 2);
        ReloadResult applied = ReloadResult.applied(4, 5);
        GCoreProblem problem = GCoreProblem.of("RELOAD_FAILED", "gcore.error.reload");
        ReloadResult rejected = ReloadResult.rejected(5, problem);

        assertEquals("ready", snapshot.value());
        assertEquals(4, snapshot.revision());
        assertEquals(2, snapshot.schemaVersion());
        assertTrue(applied.applied());
        assertEquals(4, applied.previousRevision());
        assertEquals(5, applied.activeRevision());
        assertFalse(applied.problem().isPresent());
        assertFalse(rejected.applied());
        assertSame(problem, rejected.problem().get());
        assertThrows(IllegalArgumentException.class, () -> ConfigurationSnapshot.of("x", -1, 1));
        assertThrows(IllegalArgumentException.class, () -> ConfigurationSnapshot.of("x", 0, 0));
        assertThrows(IllegalArgumentException.class, () -> ReloadResult.applied(2, 2));
        assertThrows(IllegalArgumentException.class, () -> ReloadResult.rejected(-1, problem));
    }

    @Test
    void secretValueNeverPrintsOrReturnsItsBackingArray() {
        char[] source = new char[] {'s', 'e', 'c', 'r', 'e', 't'};
        SecretValue secret = SecretValue.of(source);
        source[0] = 'x';
        char[] revealed = secret.reveal();

        assertArrayEquals(new char[] {'s', 'e', 'c', 'r', 'e', 't'}, revealed);
        assertEquals("<redacted>", secret.toString());
        revealed[0] = 'x';
        assertEquals('s', secret.reveal()[0]);
    }
}
