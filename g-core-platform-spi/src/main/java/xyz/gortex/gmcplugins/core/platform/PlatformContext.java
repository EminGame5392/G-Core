// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.platform;

import java.util.Objects;

/**
 * Immutable set of platform-owned bootstrap capabilities.
 */
public final class PlatformContext {
    private final PlatformIdentity identity;
    private final PlatformLogger logger;
    private final PlatformServicePublisher servicePublisher;

    private PlatformContext(
            PlatformIdentity identity,
            PlatformLogger logger,
            PlatformServicePublisher servicePublisher) {
        this.identity = Objects.requireNonNull(identity, "identity");
        this.logger = Objects.requireNonNull(logger, "logger");
        this.servicePublisher = Objects.requireNonNull(servicePublisher, "servicePublisher");
    }

    /**
     * Creates a platform context.
     *
     * @param identity platform identity
     * @param logger bootstrap logger
     * @param servicePublisher API publisher
     * @return platform context
     */
    public static PlatformContext of(
            PlatformIdentity identity,
            PlatformLogger logger,
            PlatformServicePublisher servicePublisher) {
        return new PlatformContext(identity, logger, servicePublisher);
    }

    /**
     * Returns the hosting platform identity.
     *
     * @return platform identity
     */
    public PlatformIdentity identity() {
        return identity;
    }

    /**
     * Returns the bootstrap logger.
     *
     * @return platform logger
     */
    public PlatformLogger logger() {
        return logger;
    }

    /**
     * Returns the API publication boundary.
     *
     * @return service publisher
     */
    public PlatformServicePublisher servicePublisher() {
        return servicePublisher;
    }
}
