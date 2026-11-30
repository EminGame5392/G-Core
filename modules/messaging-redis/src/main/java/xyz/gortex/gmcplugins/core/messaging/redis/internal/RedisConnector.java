// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.messaging.redis.internal;

/** Opens Redis connections; the seam keeps {@link RedisTransport} testable without a server. */
@FunctionalInterface
interface RedisConnector {
    /**
     * Opens an authenticated connection with the database selected.
     *
     * @return connection
     * @throws Exception when Redis cannot be reached or rejects the credentials
     */
    RedisLink open() throws Exception;
}
