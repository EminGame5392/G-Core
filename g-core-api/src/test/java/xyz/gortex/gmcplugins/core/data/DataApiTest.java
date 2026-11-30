// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.data;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import xyz.gortex.gmcplugins.core.GCoreServiceKeys;
import xyz.gortex.gmcplugins.core.result.GCoreProblem;

class DataApiTest {
    @Test
    void definitionRequiresContiguousVersionsAndSafeNames() {
        MigrationScript script = MigrationScript.common("CREATE TABLE x (id INT)");
        DatabaseDefinition definition = DatabaseDefinition.builder("galchemist")
                .profile("shared-1")
                .migration(1, "first", script)
                .migration(Migration.of(2, "second", script))
                .build();
        assertEquals("galchemist", definition.ownerId());
        assertEquals("shared-1", definition.profile());
        assertEquals(2, definition.migrations().size());
        assertEquals("default", DatabaseDefinition.builder("x").build().profile());
        assertThrows(UnsupportedOperationException.class,
                () -> definition.migrations().add(Migration.of(3, "x", script)));

        assertThrows(IllegalArgumentException.class, () -> DatabaseDefinition.builder("G-Alchemist"));
        assertThrows(IllegalArgumentException.class, () -> DatabaseDefinition.builder("1abc"));
        assertThrows(IllegalArgumentException.class,
                () -> DatabaseDefinition.builder("x").profile("Bad Profile"));
        assertThrows(IllegalArgumentException.class,
                () -> DatabaseDefinition.builder("x").migration(2, "gap", script).build());
        assertThrows(NullPointerException.class, () -> DatabaseDefinition.builder(null));
        assertThrows(NullPointerException.class,
                () -> DatabaseDefinition.builder("x").profile(null));
    }

    @Test
    void migrationsValidateVersionDescriptionAndScripts() {
        MigrationScript common = MigrationScript.common("SELECT 1");
        Migration migration = Migration.of(1, "init", common);
        assertEquals(1, migration.version());
        assertEquals("init", migration.description());
        assertSame(common, migration.script());
        assertThrows(IllegalArgumentException.class, () -> Migration.of(0, "x", common));
        assertThrows(IllegalArgumentException.class, () -> Migration.of(1, " ", common));
        char[] tooLong = new char[201];
        Arrays.fill(tooLong, 'a');
        assertThrows(IllegalArgumentException.class,
                () -> Migration.of(1, new String(tooLong), common));
        assertThrows(NullPointerException.class, () -> Migration.of(1, "x", null));

        for (SqlDialect dialect : SqlDialect.values()) {
            assertEquals("SELECT 1", common.sqlFor(dialect).get());
        }
        Map<SqlDialect, String> sql = new EnumMap<SqlDialect, String>(SqlDialect.class);
        sql.put(SqlDialect.POSTGRESQL, "SELECT 2");
        MigrationScript perDialect = MigrationScript.perDialect(sql);
        sql.put(SqlDialect.MYSQL, "changed later");
        assertEquals("SELECT 2", perDialect.sqlFor(SqlDialect.POSTGRESQL).get());
        assertFalse(perDialect.sqlFor(SqlDialect.MYSQL).isPresent());
        assertThrows(IllegalArgumentException.class,
                () -> MigrationScript.perDialect(Collections.<SqlDialect, String>emptyMap()));
        assertThrows(IllegalArgumentException.class, () -> MigrationScript.common("  "));
        assertThrows(NullPointerException.class, () -> common.sqlFor(null));
    }

    @Test
    void optionsHealthAndExceptionsAreImmutableValues() {
        DatabaseOptions defaults = DatabaseOptions.defaults();
        assertFalse(defaults.timeout().isPresent());
        assertFalse(defaults.readOnly());
        DatabaseOptions changed = defaults.withTimeout(Duration.ofSeconds(3)).withReadOnly(true);
        assertEquals(Duration.ofSeconds(3), changed.timeout().get());
        assertTrue(changed.readOnly());
        assertFalse(defaults.readOnly());
        assertThrows(IllegalArgumentException.class, () -> defaults.withTimeout(Duration.ZERO));
        assertThrows(IllegalArgumentException.class,
                () -> defaults.withTimeout(Duration.ofSeconds(-1)));

        DatabaseHealth health = DatabaseHealth.of(DatabaseStatus.DEGRADED, 3, 2);
        assertEquals(DatabaseStatus.DEGRADED, health.status());
        assertEquals(3, health.queuedOperations());
        assertEquals(2, health.activeConnections());
        assertEquals("DatabaseHealth{DEGRADED, queued=3, active=2}", health.toString());
        assertThrows(IllegalArgumentException.class,
                () -> DatabaseHealth.of(DatabaseStatus.UP, -1, 0));

        GCoreProblem problem = GCoreProblem.of(DatabaseException.TIMEOUT, "gcore.error.database");
        IllegalStateException cause = new IllegalStateException();
        DatabaseException exception = new DatabaseException(problem, cause);
        assertEquals("DB_TIMEOUT", exception.code());
        assertEquals("DB_TIMEOUT", exception.getMessage());
        assertSame(problem, exception.problem());
        assertSame(cause, exception.getCause());
        assertEquals("database", GCoreServiceKeys.DATABASE.name());
    }
}
