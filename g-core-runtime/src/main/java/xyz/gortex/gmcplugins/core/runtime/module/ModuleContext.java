// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.runtime.module;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import xyz.gortex.gmcplugins.core.runtime.service.MutableServiceRegistry;
import xyz.gortex.gmcplugins.core.runtime.service.ServiceRegistration;
import xyz.gortex.gmcplugins.core.service.ServiceKey;
import xyz.gortex.gmcplugins.core.service.ServiceRegistry;

/**
 * Runtime resources and registrations owned by one module.
 */
public final class ModuleContext {
    private final MutableServiceRegistry services;
    private final List<ServiceRegistration> registrations =
            new ArrayList<ServiceRegistration>();
    private boolean acceptingRegistrations = true;

    ModuleContext(MutableServiceRegistry services) {
        this.services = Objects.requireNonNull(services, "services");
    }

    /**
     * Returns the shared read-only service registry.
     *
     * @return service registry
     */
    public ServiceRegistry services() {
        return services;
    }

    /**
     * Publishes a service owned by this module.
     *
     * @param key service key
     * @param service service instance
     * @param <T> exposed service type
     * @return registration handle
     * @throws IllegalStateException if this context no longer accepts registrations
     */
    public synchronized <T> ServiceRegistration register(ServiceKey<T> key, T service) {
        if (!acceptingRegistrations) {
            throw new IllegalStateException("Module context no longer accepts registrations");
        }
        ServiceRegistration registration = services.register(key, service);
        registrations.add(registration);
        return registration;
    }

    synchronized void closeRegistrations() {
        acceptingRegistrations = false;
        for (int index = registrations.size() - 1; index >= 0; index--) {
            registrations.get(index).close();
        }
        registrations.clear();
    }
}
