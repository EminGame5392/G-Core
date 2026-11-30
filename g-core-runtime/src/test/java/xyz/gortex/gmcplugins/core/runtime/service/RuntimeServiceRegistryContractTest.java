// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.runtime.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import xyz.gortex.gmcplugins.core.service.ServiceKey;
import xyz.gortex.gmcplugins.core.service.ServiceRegistry;
import xyz.gortex.gmcplugins.core.service.ServiceUnavailableException;

abstract class RuntimeServiceRegistryContractTest {
    private static final ServiceKey<Runnable> WORKER =
            ServiceKey.of("gcore", "worker", Runnable.class);

    protected abstract MutableServiceRegistry createRegistry();

    @Test
    void missingServiceIsReportedWithoutNulls() {
        ServiceRegistry registry = createRegistry();

        assertFalse(registry.find(WORKER).isPresent());
        assertThrows(ServiceUnavailableException.class, () -> registry.require(WORKER));
    }

    @Test
    void registeredServiceIsAvailableThroughPublicContract() {
        MutableServiceRegistry mutableRegistry = createRegistry();
        Runnable worker = () -> { };
        mutableRegistry.register(WORKER, worker);
        ServiceRegistry registry = mutableRegistry;

        assertSame(worker, registry.find(WORKER).get());
        assertSame(worker, registry.require(WORKER));
    }

    @Test
    void publicContractRejectsNullKeys() {
        ServiceRegistry registry = createRegistry();

        assertThrows(NullPointerException.class, () -> registry.find(null));
        assertThrows(NullPointerException.class, () -> registry.require(null));
    }
}
