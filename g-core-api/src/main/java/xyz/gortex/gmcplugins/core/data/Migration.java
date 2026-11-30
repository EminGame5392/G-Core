// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.data;

import java.util.Objects;

/** Forward-only schema change identified by a positive version. */
public final class Migration {
    private final int version;
    private final String description;
    private final MigrationScript script;

    private Migration(int version, String description, MigrationScript script) {
        if (version < 1) {
            throw new IllegalArgumentException("version must be positive");
        }
        Objects.requireNonNull(description, "description");
        if (description.trim().isEmpty() || description.length() > 200) {
            throw new IllegalArgumentException("description must have 1-200 characters");
        }
        this.version = version;
        this.description = description;
        this.script = Objects.requireNonNull(script, "script");
    }

    public static Migration of(int version, String description, MigrationScript script) {
        return new Migration(version, description, script);
    }

    public int version() {
        return version;
    }

    public String description() {
        return description;
    }

    public MigrationScript script() {
        return script;
    }
}
