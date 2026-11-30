// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.platform;

import xyz.gortex.gmcplugins.core.GCoreApi;

/**
 * Publishes the stable API through facilities owned by a hosting platform.
 */
public interface PlatformServicePublisher {
    /**
     * Publishes the API until the returned handle is closed.
     *
     * @param api running G-Core API
     * @return publication lifetime handle
     */
    AutoCloseable publish(GCoreApi api);
}
