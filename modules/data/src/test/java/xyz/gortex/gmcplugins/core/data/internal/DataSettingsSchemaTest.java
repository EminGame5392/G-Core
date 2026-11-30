// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.data.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import xyz.gortex.gmcplugins.core.config.ConfigNode;
import xyz.gortex.gmcplugins.core.config.ConfigNodes;
import xyz.gortex.gmcplugins.core.config.ConfigurationDefinition;
import xyz.gortex.gmcplugins.core.data.SqlDialect;
import xyz.gortex.gmcplugins.core.result.GCoreResult;

class DataSettingsSchemaTest {
    @Test
    void decodesNetworkProfileWithDefaultsAndOwners() {
        Map<String, ConfigNode> pool = new LinkedHashMap<String, ConfigNode>();
        pool.put("max-size", ConfigNodes.scalar("4"));
        pool.put("connection-timeout", ConfigNodes.scalar("2s"));
        Map<String, ConfigNode> shared = new LinkedHashMap<String, ConfigNode>();
        shared.put("engine", ConfigNodes.scalar("postgresql"));
        shared.put("host", ConfigNodes.scalar("db.example"));
        shared.put("database", ConfigNodes.scalar("gworld"));
        shared.put("username", ConfigNodes.scalar("gcore"));
        shared.put("password", ConfigNodes.scalar("${SECRET:db-shared}"));
        shared.put("schema", ConfigNodes.scalar("per-plugin"));
        shared.put("pool", ConfigNodes.mapping(pool));
        shared.put("queue", ConfigNodes.mapping(
                Collections.singletonMap("capacity", ConfigNodes.scalar("32"))));
        shared.put("operation-timeout", ConfigNodes.scalar("3s"));
        shared.put("ssl", ConfigNodes.scalar("require"));

        GCoreResult<DataSettings> result = decode(
                Collections.singletonMap("shared", ConfigNodes.mapping(shared)),
                Collections.singletonMap("galchemist", "shared"));

        assertTrue(result.isSuccess(), () -> result.problem().get().code());
        DataSettings settings = result.value().get();
        assertEquals(2, settings.profiles().size());
        assertEquals(SqlDialect.SQLITE, settings.profiles().get("default").engine());
        ProfileSettings profile = settings.profiles().get("shared");
        assertEquals(SqlDialect.POSTGRESQL, profile.engine());
        assertEquals(5432, profile.port());
        assertEquals(4, profile.poolMaxSize());
        assertEquals(Duration.ofSeconds(2), profile.connectionTimeout());
        assertEquals(Duration.ofMinutes(30), profile.maxLifetime());
        assertEquals(32, profile.queueCapacity());
        assertEquals(Duration.ofSeconds(3), profile.operationTimeout());
        assertEquals(Duration.ofSeconds(30), profile.lockTimeout());
        assertEquals(ProfileSettings.SslMode.REQUIRE, profile.ssl());
        assertEquals(ProfileSettings.SchemaMode.PER_PLUGIN, profile.schemaMode());
        assertEquals("shared", settings.profileFor("galchemist", "default"));
        assertEquals("other", settings.profileFor("gcombat", "other"));
        assertEquals("ProfileSettings{POSTGRESQL}", profile.toString());
    }

    @Test
    void rejectsUnsafeOrInconsistentProfiles() {
        assertProblem("DB_CONFIG_HOST", network("mysql", "host", "db?x=1"));
        assertProblem("DB_CONFIG_DATABASE", network("mysql", "database", "db?allowLoadLocalInfile=true"));
        assertProblem("DB_CONFIG_USERNAME", network("mariadb", "username", ""));
        assertProblem("DB_CONFIG_PASSWORD_REFERENCE", network("mariadb", "password", "plain"));
        assertProblem("DB_CONFIG_SCHEMA_MODE", network("mysql", "schema", "per-plugin"));
        assertProblem("DB_CONFIG_DURATION", network("mysql", "operation-timeout", "0s"));
        assertProblem("DB_CONFIG_FILE", sqlite("../escape.db"));
        assertProblem("DB_CONFIG_FILE", sqlite("/abs.db"));
        assertProblem("CONFIG_UNKNOWN_KEY", network("mysql", "unknown", "x"));

        Map<String, ConfigNode> badName = Collections.singletonMap("Bad",
                ConfigNodes.mapping(Collections.singletonMap("engine", ConfigNodes.scalar("sqlite"))));
        assertEquals("DB_CONFIG_PROFILE_NAME", decode(badName,
                Collections.<String, String>emptyMap()).problem().get().code());
        Map<String, ConfigNode> none = Collections.emptyMap();
        assertEquals("DB_CONFIG_OWNER_NAME",
                decode(none, Collections.singletonMap("Bad-Owner", "default")).problem().get().code());
        assertEquals("DB_CONFIG_OWNER_PROFILE",
                decode(none, Collections.singletonMap("owner", "missing")).problem().get().code());
        assertTrue(decode(none, Collections.singletonMap("owner", "default")).isSuccess());
        assertFalse(DataSettingsSchema.schema().decode(ConfigNodes.mapping(
                Collections.<String, ConfigNode>emptyMap())).isSuccess());
    }

    @Test
    void sqliteFileAndDefinitionIdentity() {
        GCoreResult<DataSettings> result = decode(sqlite("data/other.db"),
                Collections.<String, String>emptyMap());
        assertEquals("data/other.db", result.value().get().profiles().get("local").file());
        ConfigurationDefinition<DataSettings> definition = DataSettingsSchema.definition();
        assertEquals("gcore", definition.pluginId());
        assertEquals("databases", definition.name());
        assertEquals(1, definition.version());
        assertThrows(UnsupportedOperationException.class,
                () -> DataSettingsSchema.schema().encode(DataSettings.defaults()));
        assertTrue(DataSettings.DEFAULT_YAML.contains("engine: sqlite"));
    }

    @Test
    void settingsValidateDirectConstruction() {
        Map<String, ProfileSettings> profiles = Collections.singletonMap("x", ProfileSettings.defaultSqlite());
        assertThrows(IllegalArgumentException.class, () -> DataSettings.of(profiles,
                Collections.singletonMap("owner", "missing")));
        assertThrows(IllegalArgumentException.class, () -> DataSettings.of(
                Collections.singletonMap("Bad", ProfileSettings.defaultSqlite()),
                Collections.<String, String>emptyMap()));
        assertEquals(1, DataSettings.defaults().profiles().size());
    }

    @Test
    void profileSettingsValidateAndCompare() {
        assertThrows(IllegalArgumentException.class,
                () -> ProfileSettings.builder(SqlDialect.MYSQL).poolMaxSize(0).build());
        assertThrows(IllegalArgumentException.class,
                () -> ProfileSettings.builder(SqlDialect.MYSQL).queueCapacity(0).build());
        assertThrows(IllegalArgumentException.class,
                () -> ProfileSettings.builder(SqlDialect.MYSQL).port(70_000).build());
        assertThrows(IllegalArgumentException.class, () -> ProfileSettings.builder(SqlDialect.MYSQL)
                .lockTimeout(Duration.ZERO).build());
        ProfileSettings first = ProfileSettings.builder(SqlDialect.MARIADB).port(3307).build();
        ProfileSettings same = ProfileSettings.builder(SqlDialect.MARIADB).port(3307).build();
        ProfileSettings other = ProfileSettings.builder(SqlDialect.MARIADB).password("${ENV:X}").build();
        assertEquals(first, same);
        assertEquals(first, first);
        assertEquals(first.hashCode(), same.hashCode());
        assertNotEquals(first, other);
        assertNotEquals(first, "text");
        assertEquals(3307, first.port());
        assertEquals(3306, other.port());
        assertEquals(0, ProfileSettings.defaultSqlite().port());
        assertEquals(1, ProfileSettings.defaultSqlite().workerThreads());
        assertEquals(8, first.workerThreads());
    }

    private static Map<String, ConfigNode> network(String engine, String key, String value) {
        Map<String, ConfigNode> profile = new LinkedHashMap<String, ConfigNode>();
        profile.put("engine", ConfigNodes.scalar(engine));
        profile.put("username", ConfigNodes.scalar("gcore"));
        profile.put(key, ConfigNodes.scalar(value));
        return Collections.singletonMap("net", ConfigNodes.mapping(profile));
    }

    private static Map<String, ConfigNode> sqlite(String file) {
        Map<String, ConfigNode> profile = new LinkedHashMap<String, ConfigNode>();
        profile.put("engine", ConfigNodes.scalar("sqlite"));
        profile.put("file", ConfigNodes.scalar(file));
        return Collections.singletonMap("local", ConfigNodes.mapping(profile));
    }

    private static void assertProblem(String code, Map<String, ConfigNode> profiles) {
        GCoreResult<DataSettings> result = decode(profiles, Collections.<String, String>emptyMap());
        assertFalse(result.isSuccess(), code);
        assertEquals(code, result.problem().get().code());
    }

    private static GCoreResult<DataSettings> decode(
            Map<String, ConfigNode> profiles, Map<String, String> owners) {
        Map<String, ConfigNode> ownerNodes = new LinkedHashMap<String, ConfigNode>();
        for (Map.Entry<String, String> entry : owners.entrySet()) {
            ownerNodes.put(entry.getKey(), ConfigNodes.scalar(entry.getValue()));
        }
        Map<String, ConfigNode> root = new LinkedHashMap<String, ConfigNode>();
        root.put("profiles", ConfigNodes.mapping(profiles));
        root.put("owners", ConfigNodes.mapping(ownerNodes));
        return DataSettingsSchema.schema().decode(ConfigNodes.mapping(root));
    }
}
