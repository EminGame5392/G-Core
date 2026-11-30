// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core;

import xyz.gortex.gmcplugins.core.service.ServiceRegistry;

/**
 * Stable entry point for services provided by G-Core.
 */
public interface GCoreApi {
    /**
     * Returns the registry shared by G-Core and its consumers.
     *
     * @return the service registry
     */
    ServiceRegistry services();
}
