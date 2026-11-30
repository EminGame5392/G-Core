// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.scheduler.internal;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import xyz.gortex.gmcplugins.core.result.GCoreProblem;
import xyz.gortex.gmcplugins.core.scheduler.SchedulerScope;
import xyz.gortex.gmcplugins.core.scheduler.SchedulerService;
import xyz.gortex.gmcplugins.core.scheduler.spi.SchedulerBackend;

/** Scheduler service owning every plugin scope created through it. */
public final class DefaultSchedulerService implements SchedulerService, AutoCloseable {
    private static final Pattern OWNER = Pattern.compile("[a-z0-9][a-z0-9._-]{0,63}");

    private final SchedulerBackend backend;
    private final Consumer<GCoreProblem> diagnostics;
    private final ConcurrentHashMap<DefaultSchedulerScope, Boolean> scopes =
            new ConcurrentHashMap<DefaultSchedulerScope, Boolean>();
    private final AtomicBoolean closed = new AtomicBoolean();

    public DefaultSchedulerService(
            SchedulerBackend backend, Consumer<GCoreProblem> diagnostics) {
        this.backend = Objects.requireNonNull(backend, "backend");
        this.diagnostics = Objects.requireNonNull(diagnostics, "diagnostics");
    }

    @Override
    public SchedulerScope openScope(String ownerId) {
        String checkedOwner = requireOwner(ownerId);
        if (closed.get()) throw new IllegalStateException("Scheduler service is closed");
        DefaultSchedulerScope scope = new DefaultSchedulerScope(
                checkedOwner, backend, diagnostics, this::remove);
        scopes.put(scope, Boolean.TRUE);
        if (closed.get() && scopes.remove(scope) != null) {
            scope.close();
            throw new IllegalStateException("Scheduler service is closed");
        }
        return scope;
    }

    @Override
    public void close() {
        if (!closed.compareAndSet(false, true)) return;
        List<DefaultSchedulerScope> snapshot =
                new ArrayList<DefaultSchedulerScope>(scopes.keySet());
        for (DefaultSchedulerScope scope : snapshot) scope.close();
        scopes.clear();
    }

    private void remove(DefaultSchedulerScope scope) { scopes.remove(scope); }

    private static String requireOwner(String ownerId) {
        String checked = Objects.requireNonNull(ownerId, "ownerId");
        if (!OWNER.matcher(checked).matches()) throw new IllegalArgumentException("ownerId is invalid");
        return checked;
    }
}
