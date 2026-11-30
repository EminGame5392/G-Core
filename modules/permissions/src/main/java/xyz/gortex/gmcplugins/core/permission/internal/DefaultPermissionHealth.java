// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.permission.internal;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import xyz.gortex.gmcplugins.core.permission.PermissionHealth;
import xyz.gortex.gmcplugins.core.result.GCoreProblem;

/** Tracks the first active provider failure without exposing its exception. */
public final class DefaultPermissionHealth {
    private final AtomicReference<GCoreProblem> problem = new AtomicReference<GCoreProblem>();
    private final Consumer<GCoreProblem> diagnostics;

    public DefaultPermissionHealth(Consumer<GCoreProblem> diagnostics) {
        this.diagnostics = Objects.requireNonNull(diagnostics, "diagnostics");
    }

    public void degraded(GCoreProblem failure) {
        GCoreProblem checked = Objects.requireNonNull(failure, "failure");
        if (problem.compareAndSet(null, checked)) {
            try {
                diagnostics.accept(checked);
            } catch (RuntimeException ignored) {
                return;
            }
        }
    }

    public PermissionHealth snapshot(List<ProviderEntry> entries) {
        List<String> providers = new ArrayList<String>(entries.size());
        for (ProviderEntry entry : entries) {
            providers.add(entry.id());
        }
        GCoreProblem failure = problem.get();
        return failure == null
                ? PermissionHealth.healthy(providers)
                : PermissionHealth.degraded(providers, failure);
    }
}
