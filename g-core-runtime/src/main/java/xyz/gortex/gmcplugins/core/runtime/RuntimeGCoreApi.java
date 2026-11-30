// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.runtime;

import java.util.Objects;
import xyz.gortex.gmcplugins.core.GCoreApi;
import xyz.gortex.gmcplugins.core.service.ServiceRegistry;

/**
 * Immutable runtime facade for the stable G-Core API.
 */
public final class RuntimeGCoreApi implements GCoreApi {
    private final ServiceRegistry services;

    /**
     * Creates an API facade over the runtime service registry.
     *
     * @param services runtime service registry
     */
    public RuntimeGCoreApi(ServiceRegistry services) {
        this.services = Objects.requireNonNull(services, "services");
    }

    @Override
    public ServiceRegistry services() {
        return services;
    }
}
