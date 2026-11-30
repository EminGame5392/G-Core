// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.service;

import java.util.Optional;

/**
 * Read-only view of services available through G-Core.
 */
public interface ServiceRegistry {
    /**
     * Finds a service by its complete typed identity.
     *
     * @param key service key
     * @param <T> exposed service type
     * @return the service, or an empty value when it is unavailable
     * @throws NullPointerException if {@code key} is {@code null}
     */
    <T> Optional<T> find(ServiceKey<T> key);

    /**
     * Returns a required service.
     *
     * @param key service key
     * @param <T> exposed service type
     * @return the service
     * @throws NullPointerException if {@code key} is {@code null}
     * @throws ServiceUnavailableException if the service is unavailable
     */
    <T> T require(ServiceKey<T> key) throws ServiceUnavailableException;
}
