// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.config;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

/** Immutable registration definition for a typed configuration. */
public final class ConfigurationDefinition<T> {
    private static final Pattern IDENTITY = Pattern.compile("[a-z0-9][a-z0-9._-]{0,63}");

    private final String pluginId;
    private final String name;
    private final int version;
    private final ConfigurationSchema<T> schema;
    private final List<MigrationStep> migrations;
    private final UnknownKeyPolicy unknownKeyPolicy;

    private ConfigurationDefinition(
            String pluginId,
            String name,
            int version,
            ConfigurationSchema<T> schema,
            List<MigrationStep> migrations,
            UnknownKeyPolicy unknownKeyPolicy) {
        this.pluginId = requireIdentity(pluginId, "pluginId");
        this.name = requireIdentity(name, "name");
        if (version < 1) {
            throw new IllegalArgumentException("version must be positive");
        }
        this.version = version;
        this.schema = Objects.requireNonNull(schema, "schema");
        this.migrations = Collections.unmodifiableList(
                new ArrayList<MigrationStep>(Objects.requireNonNull(migrations, "migrations")));
        for (MigrationStep migration : this.migrations) {
            Objects.requireNonNull(migration, "migration");
        }
        this.unknownKeyPolicy = Objects.requireNonNull(unknownKeyPolicy, "unknownKeyPolicy");
    }

    public static <T> ConfigurationDefinition<T> of(
            String pluginId, String name, int version, ConfigurationSchema<T> schema) {
        return new ConfigurationDefinition<T>(
                pluginId,
                name,
                version,
                schema,
                Collections.<MigrationStep>emptyList(),
                UnknownKeyPolicy.REJECT);
    }

    public ConfigurationDefinition<T> withMigrations(List<MigrationStep> values) {
        return new ConfigurationDefinition<T>(
                pluginId, name, version, schema, values, unknownKeyPolicy);
    }

    public ConfigurationDefinition<T> withUnknownKeyPolicy(UnknownKeyPolicy value) {
        return new ConfigurationDefinition<T>(
                pluginId, name, version, schema, migrations, value);
    }

    public String pluginId() {
        return pluginId;
    }

    public String name() {
        return name;
    }

    public int version() {
        return version;
    }

    public ConfigurationSchema<T> schema() {
        return schema;
    }

    public List<MigrationStep> migrations() {
        return migrations;
    }

    public UnknownKeyPolicy unknownKeyPolicy() {
        return unknownKeyPolicy;
    }

    private static String requireIdentity(String value, String field) {
        Objects.requireNonNull(value, field);
        if (!IDENTITY.matcher(value).matches()) {
            throw new IllegalArgumentException(field + " must match " + IDENTITY.pattern());
        }
        return value;
    }
}
