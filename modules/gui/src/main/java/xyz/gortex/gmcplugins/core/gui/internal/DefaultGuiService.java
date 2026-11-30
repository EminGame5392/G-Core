// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.gui.internal;

import java.util.ArrayList;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import xyz.gortex.gmcplugins.core.gui.GuiScope;
import xyz.gortex.gmcplugins.core.gui.GuiService;
import xyz.gortex.gmcplugins.core.gui.spi.GuiBackend;
import xyz.gortex.gmcplugins.core.result.GCoreProblem;
import xyz.gortex.gmcplugins.core.scheduler.SchedulerService;

/** Default GUI service coordinating scopes and player session ownership. */
public final class DefaultGuiService implements GuiService, AutoCloseable {
    private static final Pattern OWNER = Pattern.compile("[a-z0-9][a-z0-9._-]{0,63}");

    private final SchedulerService scheduler;
    private final GuiBackend backend;
    private final Executor actionExecutor;
    private final Consumer<GCoreProblem> diagnostics;
    private final ConcurrentHashMap<DefaultGuiScope, Boolean> scopes =
            new ConcurrentHashMap<DefaultGuiScope, Boolean>();
    private final ConcurrentHashMap<UUID, DefaultGuiSession> activeSessions =
            new ConcurrentHashMap<UUID, DefaultGuiSession>();
    private final AtomicBoolean closed = new AtomicBoolean();

    public DefaultGuiService(
            SchedulerService scheduler,
            GuiBackend backend,
            Executor actionExecutor,
            Consumer<GCoreProblem> diagnostics) {
        this.scheduler = Objects.requireNonNull(scheduler, "scheduler");
        this.backend = Objects.requireNonNull(backend, "backend");
        this.actionExecutor = Objects.requireNonNull(actionExecutor, "actionExecutor");
        this.diagnostics = Objects.requireNonNull(diagnostics, "diagnostics");
    }

    @Override
    public GuiScope openScope(String ownerId) {
        String checkedOwner = requireOwner(ownerId);
        if (closed.get()) throw new IllegalStateException("GUI service is closed");
        DefaultGuiScope scope = new DefaultGuiScope(
                checkedOwner,
                this,
                scheduler.openScope(checkedOwner),
                backend,
                actionExecutor,
                diagnostics);
        scopes.put(scope, Boolean.TRUE);
        if (closed.get() && scopes.remove(scope) != null) {
            scope.close();
            throw new IllegalStateException("GUI service is closed");
        }
        return scope;
    }

    @Override
    public void close() {
        if (!closed.compareAndSet(false, true)) return;
        for (DefaultGuiScope scope : new ArrayList<DefaultGuiScope>(scopes.keySet())) {
            scope.shutdown();
        }
        scopes.clear();
    }

    DefaultGuiSession activate(DefaultGuiSession session) {
        return activeSessions.put(session.subject().playerId(), session);
    }

    void deactivate(DefaultGuiSession session) {
        activeSessions.remove(session.subject().playerId(), session);
    }

    void remove(DefaultGuiScope scope) {
        scopes.remove(scope);
    }

    private static String requireOwner(String ownerId) {
        String checked = Objects.requireNonNull(ownerId, "ownerId");
        if (!OWNER.matcher(checked).matches()) throw new IllegalArgumentException("ownerId is invalid");
        return checked;
    }
}
