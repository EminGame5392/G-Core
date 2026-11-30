// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.data.internal;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;
import xyz.gortex.gmcplugins.core.data.DatabaseDefinition;

/** Operator database configuration: named profiles and owner-to-profile mapping. */
public final class DataSettings {
    public static final String DEFAULT_PROFILE = "default";

    /** Default {@code configs/gcore/databases.yml} written by platforms on first start. */
    public static final String DEFAULT_YAML = String.join("\n",
            "# G-Core database profiles. Changes apply after a server restart.",
            "# engine: sqlite | mysql | mariadb | postgresql",
            "# Network profiles take passwords only as ${SECRET:key} or ${ENV:NAME} references.",
            "schema-version: 1",
            "profiles:",
            "  default:",
            "    engine: sqlite",
            "    file: data/gcore.db",
            "# Example of a shared PostgreSQL profile:",
            "#  shared:",
            "#    engine: postgresql",
            "#    host: 127.0.0.1",
            "#    port: 5432",
            "#    database: gcore",
            "#    username: gcore",
            "#    password: ${SECRET:db-shared}",
            "#    schema: per-plugin",
            "#    pool: { max-size: 8, connection-timeout: 5s, max-lifetime: 30m }",
            "#    queue: { capacity: 256 }",
            "#    operation-timeout: 10s",
            "#    lock-timeout: 30s",
            "#    ssl: prefer",
            "owners: {}",
            "");

    private static final Pattern PROFILE = Pattern.compile(DatabaseDefinition.PROFILE_PATTERN);
    private static final Pattern OWNER = Pattern.compile(DatabaseDefinition.OWNER_PATTERN);

    private final Map<String, ProfileSettings> profiles;
    private final Map<String, String> owners;

    private DataSettings(Map<String, ProfileSettings> profiles, Map<String, String> owners) {
        Map<String, ProfileSettings> copy = new LinkedHashMap<String, ProfileSettings>();
        copy.put(DEFAULT_PROFILE, ProfileSettings.defaultSqlite());
        for (Map.Entry<String, ProfileSettings> entry
                : Objects.requireNonNull(profiles, "profiles").entrySet()) {
            requireMatch(PROFILE, entry.getKey(), "profile");
            copy.put(entry.getKey(), Objects.requireNonNull(entry.getValue(), "profile settings"));
        }
        Map<String, String> ownerCopy = new LinkedHashMap<String, String>();
        for (Map.Entry<String, String> entry
                : Objects.requireNonNull(owners, "owners").entrySet()) {
            requireMatch(OWNER, entry.getKey(), "owner");
            String profile = Objects.requireNonNull(entry.getValue(), "owner profile");
            if (!copy.containsKey(profile)) {
                throw new IllegalArgumentException("owner " + entry.getKey()
                        + " refers to unknown profile " + profile);
            }
            ownerCopy.put(entry.getKey(), profile);
        }
        this.profiles = Collections.unmodifiableMap(copy);
        this.owners = Collections.unmodifiableMap(ownerCopy);
    }

    /**
     * Creates settings; the {@code default} SQLite profile is added when absent.
     *
     * @param profiles named profiles
     * @param owners owner to profile mapping
     * @return settings
     */
    public static DataSettings of(
            Map<String, ProfileSettings> profiles, Map<String, String> owners) {
        return new DataSettings(profiles, owners);
    }

    public static DataSettings defaults() {
        return of(Collections.<String, ProfileSettings>emptyMap(),
                Collections.<String, String>emptyMap());
    }

    public Map<String, ProfileSettings> profiles() {
        return profiles;
    }

    public Map<String, String> owners() {
        return owners;
    }

    /**
     * Resolves the profile name an owner uses: operator mapping first, then the request.
     *
     * @param ownerId owner
     * @param requested profile requested by the plugin
     * @return profile name, possibly unknown
     */
    String profileFor(String ownerId, String requested) {
        String mapped = owners.get(ownerId);
        return mapped != null ? mapped : requested;
    }

    private static void requireMatch(Pattern pattern, String value, String field) {
        Objects.requireNonNull(value, field);
        if (!pattern.matcher(value).matches()) {
            throw new IllegalArgumentException(field + " must match " + pattern.pattern());
        }
    }
}
