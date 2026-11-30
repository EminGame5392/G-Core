// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.gui.internal;

import java.util.ArrayList;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import xyz.gortex.gmcplugins.core.gui.GuiResult;
import xyz.gortex.gmcplugins.core.gui.GuiScope;
import xyz.gortex.gmcplugins.core.gui.GuiScreen;
import xyz.gortex.gmcplugins.core.gui.GuiSubject;
import xyz.gortex.gmcplugins.core.gui.spi.GuiBackend;
import xyz.gortex.gmcplugins.core.result.GCoreProblem;
import xyz.gortex.gmcplugins.core.scheduler.EntityTarget;
import xyz.gortex.gmcplugins.core.scheduler.SchedulerScope;

final class DefaultGuiScope implements GuiScope {
    private final String ownerId;
    private final DefaultGuiService service;
    private final SchedulerScope schedulerScope;
    private final GuiBackend backend;
    private final Executor actionExecutor;
    private final Consumer<GCoreProblem> diagnostics;
    private final ConcurrentHashMap<DefaultGuiSession, Boolean> sessions =
            new ConcurrentHashMap<DefaultGuiSession, Boolean>();
    private final AtomicBoolean closed = new AtomicBoolean();

    DefaultGuiScope(
            String ownerId,
            DefaultGuiService service,
            SchedulerScope schedulerScope,
            GuiBackend backend,
            Executor actionExecutor,
            Consumer<GCoreProblem> diagnostics) {
        this.ownerId = Objects.requireNonNull(ownerId, "ownerId");
        this.service = Objects.requireNonNull(service, "service");
        this.schedulerScope = Objects.requireNonNull(schedulerScope, "schedulerScope");
        this.backend = Objects.requireNonNull(backend, "backend");
        this.actionExecutor = Objects.requireNonNull(actionExecutor, "actionExecutor");
        this.diagnostics = Objects.requireNonNull(diagnostics, "diagnostics");
    }

    @Override public String ownerId() { return ownerId; }
    @Override public boolean closed() { return closed.get(); }

    @Override
    public CompletionStage<GuiResult> open(GuiSubject subject, GuiScreen screen) {
        GuiSubject checkedSubject = Objects.requireNonNull(subject, "subject");
        GuiScreen checkedScreen = Objects.requireNonNull(screen, "screen");
        if (closed.get()) return completed(scopeClosed());
        DefaultGuiSession session = new DefaultGuiSession(
                checkedSubject,
                checkedScreen,
                this,
                service,
                schedulerScope.entity(EntityTarget.of(checkedSubject.playerId())),
                backend,
                actionExecutor,
                diagnostics);
        sessions.put(session, Boolean.TRUE);
        if (closed.get()) session.closeFromScope();
        return session.openSession();
    }

    @Override
    public void close() {
        if (!closed.compareAndSet(false, true)) return;
        for (DefaultGuiSession session : new ArrayList<DefaultGuiSession>(sessions.keySet())) {
            session.closeFromScope();
        }
        closeSchedulerWhenEmpty();
    }

    void shutdown() {
        closed.set(true);
        for (DefaultGuiSession session : new ArrayList<DefaultGuiSession>(sessions.keySet())) {
            session.abandon();
        }
        sessions.clear();
        closeSchedulerWhenEmpty();
    }

    void sessionClosed(DefaultGuiSession session) {
        sessions.remove(session);
        closeSchedulerWhenEmpty();
    }

    private void closeSchedulerWhenEmpty() {
        if (!closed.get() || !sessions.isEmpty()) return;
        schedulerScope.close();
        service.remove(this);
    }

    private static GuiResult scopeClosed() {
        return GuiResult.failure(
                GuiResult.Status.REJECTED,
                GCoreProblem.of("GUI_SCOPE_CLOSED", "gcore.error.gui.scope-closed"));
    }

    private static CompletionStage<GuiResult> completed(GuiResult result) {
        return CompletableFuture.completedFuture(result);
    }
}
