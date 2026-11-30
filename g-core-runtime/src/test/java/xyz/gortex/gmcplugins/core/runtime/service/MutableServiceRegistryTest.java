// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.runtime.service;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import xyz.gortex.gmcplugins.core.service.ServiceKey;

final class MutableServiceRegistryTest extends RuntimeServiceRegistryContractTest {
    private static final ServiceKey<Runnable> WORKER =
            ServiceKey.of("gcore", "worker", Runnable.class);

    @Override
    protected MutableServiceRegistry createRegistry() {
        return new MutableServiceRegistry();
    }

    @Test
    void rejectsDuplicateRegistration() {
        MutableServiceRegistry registry = createRegistry();
        registry.register(WORKER, () -> { });

        assertThrows(IllegalStateException.class, () -> registry.register(WORKER, () -> { }));
    }

    @Test
    @SuppressWarnings({"rawtypes", "unchecked"})
    void rejectsServiceWithWrongRuntimeType() {
        MutableServiceRegistry registry = createRegistry();
        ServiceKey rawKey = WORKER;

        assertThrows(IllegalArgumentException.class, () -> registry.register(rawKey, "not-a-worker"));
        assertFalse(registry.find(WORKER).isPresent());
    }

    @Test
    void registrationCloseIsIdempotent() {
        MutableServiceRegistry registry = createRegistry();
        ServiceRegistration registration = registry.register(WORKER, () -> { });

        registration.close();
        registration.close();

        assertFalse(registration.active());
        assertFalse(registry.find(WORKER).isPresent());
    }

    @Test
    void closingOldHandleCannotRemoveNewRegistration() {
        MutableServiceRegistry registry = createRegistry();
        Runnable first = () -> { };
        Runnable second = () -> { };

        ServiceRegistration firstRegistration = registry.register(WORKER, first);
        firstRegistration.close();
        ServiceRegistration secondRegistration = registry.register(WORKER, second);
        firstRegistration.close();

        assertFalse(firstRegistration.active());
        assertTrue(secondRegistration.active());
        assertSame(second, registry.require(WORKER));
    }

    @Test
    void registerRejectsNullArguments() {
        MutableServiceRegistry registry = createRegistry();
        ServiceKey<Runnable> nullKey = null;
        Runnable worker = () -> { };

        assertThrows(NullPointerException.class, () -> registry.register(nullKey, worker));
        assertThrows(NullPointerException.class, () -> registry.register(WORKER, null));
    }

    @RepeatedTest(3)
    void concurrentReadersObserveRegisteredInstanceOrAbsenceAfterClose() throws Exception {
        int readerCount = 16;
        int readsPerThread = 10_000;
        MutableServiceRegistry registry = createRegistry();
        Runnable worker = () -> { };
        ServiceRegistration registration = registry.register(WORKER, worker);
        CountDownLatch ready = new CountDownLatch(readerCount);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService readers = Executors.newFixedThreadPool(readerCount);

        try {
            List<Future<?>> results = new ArrayList<Future<?>>(readerCount);
            for (int thread = 0; thread < readerCount; thread++) {
                results.add(readers.submit(() -> {
                    ready.countDown();
                    start.await();
                    for (int read = 0; read < readsPerThread; read++) {
                        Optional<Runnable> found = registry.find(WORKER);
                        if (found.isPresent()) {
                            assertSame(worker, found.get());
                        }
                    }
                    return null;
                }));
            }

            assertTrue(ready.await(10, SECONDS));
            start.countDown();
            registration.close();

            for (Future<?> result : results) {
                result.get(10, SECONDS);
            }
        } finally {
            readers.shutdownNow();
        }

        assertFalse(registration.active());
        assertFalse(registry.find(WORKER).isPresent());
    }
}
