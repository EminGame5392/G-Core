// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.data.internal;

import java.time.Duration;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;
import xyz.gortex.gmcplugins.core.config.ConfigCodec;
import xyz.gortex.gmcplugins.core.config.ConfigNode;
import xyz.gortex.gmcplugins.core.config.ConfigValidation;
import xyz.gortex.gmcplugins.core.config.ConfigurationDefinition;
import xyz.gortex.gmcplugins.core.config.ConfigurationSchema;
import xyz.gortex.gmcplugins.core.config.Schemas;
import xyz.gortex.gmcplugins.core.data.DatabaseDefinition;
import xyz.gortex.gmcplugins.core.data.SqlDialect;
import xyz.gortex.gmcplugins.core.result.GCoreProblem;
import xyz.gortex.gmcplugins.core.result.GCoreResult;

/** Typed schema v1 of {@code configs/gcore/databases.yml}. */
public final class DataSettingsSchema {
    public static final String PLUGIN_ID = "gcore";
    public static final String NAME = "databases";
    public static final int VERSION = 1;

    private static final Pattern HOST = Pattern.compile(
            "[A-Za-z0-9](?:[A-Za-z0-9.-]{0,251}[A-Za-z0-9])?|\\[[0-9A-Fa-f:.]{2,45}]");
    private static final Pattern DATABASE = Pattern.compile("[A-Za-z0-9_][A-Za-z0-9_$-]{0,63}");
    private static final Pattern USERNAME = Pattern.compile("[A-Za-z0-9_][A-Za-z0-9_.@$-]{0,63}");
    private static final Pattern SECRET_REFERENCE = Pattern.compile(
            "\\$\\{SECRET:[a-z0-9][a-z0-9._-]{0,127}}|\\$\\{ENV:[A-Za-z_][A-Za-z0-9_]*}");
    private static final Pattern FILE = Pattern.compile("[A-Za-z0-9_][A-Za-z0-9_./-]{0,254}");
    private static final Pattern PROFILE_NAME =
            Pattern.compile(DatabaseDefinition.PROFILE_PATTERN);
    private static final Pattern OWNER = Pattern.compile(DatabaseDefinition.OWNER_PATTERN);

    private DataSettingsSchema() {
        throw new AssertionError("No instances");
    }

    /**
     * Returns the configuration definition registered by platforms.
     *
     * @return definition of {@code gcore/databases}
     */
    public static ConfigurationDefinition<DataSettings> definition() {
        return ConfigurationDefinition.of(PLUGIN_ID, NAME, VERSION, schema());
    }

    static ConfigurationSchema<DataSettings> schema() {
        ConfigurationSchema<Raw> raw = Schemas.object(Raw::new)
                .required("profiles", Schemas.map(profile()), (r, v) -> r.profiles = v)
                .optional("owners", Schemas.map(Schemas.string()),
                        Collections.<String, String>emptyMap(), (r, v) -> r.owners = v)
                .build(r -> r);
        ConfigCodec<DataSettings> codec = new ConfigCodec<DataSettings>() {
            @Override
            public GCoreResult<DataSettings> decode(ConfigNode node) {
                GCoreResult<Raw> decoded = raw.decode(node);
                if (!decoded.isSuccess()) {
                    return GCoreResult.failure(decoded.problem().get());
                }
                Raw value = decoded.value().get();
                for (String name : value.profiles.keySet()) {
                    if (!PROFILE_NAME.matcher(name).matches()) {
                        return invalid("DB_CONFIG_PROFILE_NAME", name);
                    }
                }
                for (Map.Entry<String, String> owner : value.owners.entrySet()) {
                    if (!OWNER.matcher(owner.getKey()).matches()) {
                        return invalid("DB_CONFIG_OWNER_NAME", owner.getKey());
                    }
                    if (!value.profiles.containsKey(owner.getValue())
                            && !DataSettings.DEFAULT_PROFILE.equals(owner.getValue())) {
                        return invalid("DB_CONFIG_OWNER_PROFILE", owner.getKey());
                    }
                }
                return GCoreResult.success(DataSettings.of(value.profiles, value.owners));
            }

            @Override
            public ConfigNode encode(DataSettings value) {
                throw new UnsupportedOperationException("databases.yml is written by operators");
            }
        };
        return Schemas.custom(codec, value -> ConfigValidation.valid());
    }

    private static ConfigurationSchema<ProfileSettings> profile() {
        Map<String, SqlDialect> engines = new LinkedHashMap<String, SqlDialect>();
        engines.put("sqlite", SqlDialect.SQLITE);
        engines.put("mysql", SqlDialect.MYSQL);
        engines.put("mariadb", SqlDialect.MARIADB);
        engines.put("postgresql", SqlDialect.POSTGRESQL);
        Map<String, ProfileSettings.SchemaMode> schemas =
                new LinkedHashMap<String, ProfileSettings.SchemaMode>();
        schemas.put("public", ProfileSettings.SchemaMode.PUBLIC);
        schemas.put("per-plugin", ProfileSettings.SchemaMode.PER_PLUGIN);
        Map<String, ProfileSettings.SslMode> ssl = new LinkedHashMap<String, ProfileSettings.SslMode>();
        ssl.put("disable", ProfileSettings.SslMode.DISABLE);
        ssl.put("prefer", ProfileSettings.SslMode.PREFER);
        ssl.put("require", ProfileSettings.SslMode.REQUIRE);

        ProfileSettings defaults = ProfileSettings.builder(SqlDialect.SQLITE).build();
        ConfigurationSchema<Pool> pool = Schemas.object(Pool::new)
                .optional("max-size", Schemas.integer(1, ProfileSettings.MAX_POOL_SIZE),
                        defaults.poolMaxSize(), (p, v) -> p.maxSize = v)
                .optional("connection-timeout", positive(), defaults.connectionTimeout(),
                        (p, v) -> p.connectionTimeout = v)
                .optional("max-lifetime", positive(), defaults.maxLifetime(),
                        (p, v) -> p.maxLifetime = v)
                .build(p -> p);
        ConfigurationSchema<Integer> queue = Schemas.object(Pool::new)
                .optional("capacity", Schemas.integer(1, ProfileSettings.MAX_QUEUE_CAPACITY),
                        defaults.queueCapacity(), (p, v) -> p.maxSize = v)
                .build(p -> p.maxSize);
        ConfigurationSchema<ProfileSettings> profile = Schemas.object(ProfileSettings.Builder::new)
                .required("engine", Schemas.enumeration(engines), ProfileSettings.Builder::engine)
                .optional("file", Schemas.string(), defaults.file(), ProfileSettings.Builder::file)
                .optional("host", Schemas.string(), defaults.host(), ProfileSettings.Builder::host)
                .optional("port", Schemas.integer(0, 65_535), 0, ProfileSettings.Builder::port)
                .optional("database", Schemas.string(), defaults.database(),
                        ProfileSettings.Builder::database)
                .optional("username", Schemas.string(), "", ProfileSettings.Builder::username)
                .optional("password", Schemas.string(), "", ProfileSettings.Builder::password)
                .optional("schema", Schemas.enumeration(schemas), ProfileSettings.SchemaMode.PUBLIC,
                        ProfileSettings.Builder::schemaMode)
                .optional("pool", pool, new Pool(), (b, p) -> b.poolMaxSize(p.maxSize)
                        .connectionTimeout(p.connectionTimeout).maxLifetime(p.maxLifetime))
                .optional("queue", queue, defaults.queueCapacity(),
                        ProfileSettings.Builder::queueCapacity)
                .optional("operation-timeout", positive(), defaults.operationTimeout(),
                        ProfileSettings.Builder::operationTimeout)
                .optional("lock-timeout", positive(), defaults.lockTimeout(),
                        ProfileSettings.Builder::lockTimeout)
                .optional("ssl", Schemas.enumeration(ssl), ProfileSettings.SslMode.PREFER,
                        ProfileSettings.Builder::ssl)
                .build(ProfileSettings.Builder::build);
        return Schemas.validated(profile, DataSettingsSchema::validateProfile);
    }

    static ConfigValidation validateProfile(ProfileSettings value) {
        if (value.engine() == SqlDialect.SQLITE) {
            String file = value.file();
            if (!FILE.matcher(file).matches() || file.contains("..") || file.startsWith("/")) {
                return problem("DB_CONFIG_FILE");
            }
            return ConfigValidation.valid();
        }
        if (!HOST.matcher(value.host()).matches()) {
            return problem("DB_CONFIG_HOST");
        }
        if (!DATABASE.matcher(value.database()).matches()) {
            return problem("DB_CONFIG_DATABASE");
        }
        if (!USERNAME.matcher(value.username()).matches()) {
            return problem("DB_CONFIG_USERNAME");
        }
        if (!value.passwordReference().isEmpty()
                && !SECRET_REFERENCE.matcher(value.passwordReference()).matches()) {
            return problem("DB_CONFIG_PASSWORD_REFERENCE");
        }
        if (value.schemaMode() == ProfileSettings.SchemaMode.PER_PLUGIN
                && value.engine() != SqlDialect.POSTGRESQL) {
            return problem("DB_CONFIG_SCHEMA_MODE");
        }
        return ConfigValidation.valid();
    }

    private static ConfigurationSchema<Duration> positive() {
        return Schemas.validated(Schemas.duration(), value -> value.isZero()
                ? problem("DB_CONFIG_DURATION")
                : ConfigValidation.valid());
    }

    private static ConfigValidation problem(String code) {
        return ConfigValidation.invalid(Collections.singletonList(
                GCoreProblem.of(code, "gcore.error.config")));
    }

    private static <T> GCoreResult<T> invalid(String code, String field) {
        return GCoreResult.failure(GCoreProblem.of(code, "gcore.error.config")
                .withContext(Collections.singletonMap("field", field)));
    }

    private static final class Raw {
        private Map<String, ProfileSettings> profiles;
        private Map<String, String> owners;
    }

    private static final class Pool {
        private int maxSize = 8;
        private Duration connectionTimeout = Duration.ofSeconds(5);
        private Duration maxLifetime = Duration.ofMinutes(30);
    }
}
