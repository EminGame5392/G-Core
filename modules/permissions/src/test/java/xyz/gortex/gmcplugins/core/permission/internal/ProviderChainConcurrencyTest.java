// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.permission.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import xyz.gortex.gmcplugins.core.permission.PermissionDecision;
import xyz.gortex.gmcplugins.core.permission.PermissionProvider;
import xyz.gortex.gmcplugins.core.permission.PermissionProviderRegistration;
import xyz.gortex.gmcplugins.core.permission.PermissionProviderTier;

class ProviderChainConcurrencyTest {
    @Test
    void inFlightSnapshotSurvivesConcurrentClose() throws Exception {
        ProviderChain chain = new ProviderChain();
        CountDownLatch captured = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        PermissionProvider provider = new PermissionProvider() {
            @Override
            public String id() {
                return "platform";
            }

            @Override
            public PermissionProviderTier tier() {
                return PermissionProviderTier.PLATFORM;
            }

            @Override
            public PermissionDecision check(
                    xyz.gortex.gmcplugins.core.permission.PermissionRequest request) {
                return PermissionDecision.allow("platform");
            }
        };
        PermissionProviderRegistration registration = chain.register(provider);
        ExecutorService worker = Executors.newSingleThreadExecutor();
        try {
            Future<List<ProviderEntry>> snapshot = worker.submit(() -> {
                List<ProviderEntry> value = chain.snapshot();
                captured.countDown();
                release.await();
                return value;
            });
            captured.await();
            registration.close();
            release.countDown();

            assertEquals(1, snapshot.get().size());
            assertEquals(0, chain.snapshot().size());
        } finally {
            worker.shutdownNow();
        }
    }
}
