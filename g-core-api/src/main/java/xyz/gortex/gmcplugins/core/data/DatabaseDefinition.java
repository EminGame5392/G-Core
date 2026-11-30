// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.data;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

/** Immutable storage definition of one owner. */
public final class DatabaseDefinition {
    /** Owner IDs become table prefixes and PostgreSQL schema names. */
    public static final String OWNER_PATTERN = "[a-z][a-z0-9_]{0,31}";
    /** Logical table names accepted by {@code table(String)}. */
    public static final String TABLE_PATTERN = "[a-z][a-z0-9_]{0,40}";
    /** Profile names in {@code databases.yml}. */
    public static final String PROFILE_PATTERN = "[a-z][a-z0-9_-]{0,31}";

    private static final Pattern OWNER = Pattern.compile(OWNER_PATTERN);
    private static final Pattern PROFILE = Pattern.compile(PROFILE_PATTERN);

    private final String ownerId;
    private final String profile;
    private final List<Migration> migrations;

    private DatabaseDefinition(Builder builder) {
        this.ownerId = builder.ownerId;
        this.profile = builder.profile;
        this.migrations = Collections.unmodifiableList(
                new ArrayList<Migration>(builder.migrations));
        for (int index = 0; index < migrations.size(); index++) {
            if (migrations.get(index).version() != index + 1) {
                throw new IllegalArgumentException(
                        "migration versions must be 1..n without gaps, found "
                                + migrations.get(index).version()
                                + " at position " + (index + 1));
            }
        }
    }

    /**
     * Starts a definition.
     *
     * @param ownerId owner ID matching {@link #OWNER_PATTERN}
     * @return builder with the {@code default} profile
     */
    public static Builder builder(String ownerId) {
        return new Builder(ownerId);
    }

    public String ownerId() {
        return ownerId;
    }

    /**
     * Returns the requested profile; the operator mapping in {@code databases.yml} wins.
     *
     * @return requested profile
     */
    public String profile() {
        return profile;
    }

    public List<Migration> migrations() {
        return migrations;
    }

    /** Mutable builder of {@link DatabaseDefinition}. */
    public static final class Builder {
        private final String ownerId;
        private final List<Migration> migrations = new ArrayList<Migration>();
        private String profile = "default";

        private Builder(String ownerId) {
            Objects.requireNonNull(ownerId, "ownerId");
            if (!OWNER.matcher(ownerId).matches()) {
                throw new IllegalArgumentException("ownerId must match " + OWNER_PATTERN);
            }
            this.ownerId = ownerId;
        }

        public Builder profile(String value) {
            Objects.requireNonNull(value, "profile");
            if (!PROFILE.matcher(value).matches()) {
                throw new IllegalArgumentException("profile must match " + PROFILE_PATTERN);
            }
            this.profile = value;
            return this;
        }

        public Builder migration(Migration value) {
            migrations.add(Objects.requireNonNull(value, "migration"));
            return this;
        }

        public Builder migration(int version, String description, MigrationScript script) {
            return migration(Migration.of(version, description, script));
        }

        public DatabaseDefinition build() {
            return new DatabaseDefinition(this);
        }
    }
}
