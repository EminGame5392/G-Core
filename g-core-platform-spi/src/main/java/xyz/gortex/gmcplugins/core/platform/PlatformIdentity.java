// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.platform;

import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Stable name and reported version of a hosting platform.
 */
public final class PlatformIdentity {
    private static final Pattern NAME_FORMAT = Pattern.compile("[a-z0-9][a-z0-9._-]{0,63}");

    private final String name;
    private final String version;

    private PlatformIdentity(String name, String version) {
        this.name = Objects.requireNonNull(name, "name");
        this.version = Objects.requireNonNull(version, "version");
        if (!NAME_FORMAT.matcher(name).matches()) {
            throw new IllegalArgumentException(
                    "Platform name must match " + NAME_FORMAT.pattern() + ": " + name);
        }
        if (version.trim().isEmpty()) {
            throw new IllegalArgumentException("Platform version must not be blank");
        }
    }

    /**
     * Creates a platform identity.
     *
     * @param name stable lowercase platform name
     * @param version reported platform version
     * @return platform identity
     */
    public static PlatformIdentity of(String name, String version) {
        return new PlatformIdentity(name, version);
    }

    /**
     * Returns the stable platform name.
     *
     * @return platform name
     */
    public String name() {
        return name;
    }

    /**
     * Returns the reported platform version.
     *
     * @return platform version
     */
    public String version() {
        return version;
    }

    @Override
    public String toString() {
        return name + '@' + version;
    }
}
