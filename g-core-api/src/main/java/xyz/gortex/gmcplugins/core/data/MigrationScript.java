// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.data;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * SQL text of one migration. Statements are separated by {@code ;} outside of quotes,
 * comments and PostgreSQL dollar-quoted strings. MySQL {@code DELIMITER} is not supported.
 */
public final class MigrationScript {
    private final Map<SqlDialect, String> sql;
    private final String common;

    private MigrationScript(Map<SqlDialect, String> sql, String common) {
        this.sql = sql;
        this.common = common;
    }

    /**
     * Uses the same SQL on every engine.
     *
     * @param sql non-blank script
     * @return script
     */
    public static MigrationScript common(String sql) {
        return new MigrationScript(Collections.<SqlDialect, String>emptyMap(), requireSql(sql));
    }

    /**
     * Uses engine-specific SQL. Opening the storage on an engine without a script fails.
     *
     * @param sql scripts by dialect
     * @return script
     */
    public static MigrationScript perDialect(Map<SqlDialect, String> sql) {
        Objects.requireNonNull(sql, "sql");
        if (sql.isEmpty()) {
            throw new IllegalArgumentException("at least one dialect is required");
        }
        EnumMap<SqlDialect, String> copy = new EnumMap<SqlDialect, String>(SqlDialect.class);
        for (Map.Entry<SqlDialect, String> entry : sql.entrySet()) {
            copy.put(Objects.requireNonNull(entry.getKey(), "dialect"),
                    requireSql(entry.getValue()));
        }
        return new MigrationScript(Collections.unmodifiableMap(copy), null);
    }

    /**
     * Returns the script for an engine.
     *
     * @param dialect target engine
     * @return script, or empty when this migration does not support the engine
     */
    public Optional<String> sqlFor(SqlDialect dialect) {
        Objects.requireNonNull(dialect, "dialect");
        return common != null ? Optional.of(common) : Optional.ofNullable(sql.get(dialect));
    }

    private static String requireSql(String value) {
        Objects.requireNonNull(value, "sql");
        if (value.trim().isEmpty()) {
            throw new IllegalArgumentException("sql must not be blank");
        }
        return value;
    }
}
