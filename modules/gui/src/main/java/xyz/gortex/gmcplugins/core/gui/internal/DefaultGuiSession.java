// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.gui.internal;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import xyz.gortex.gmcplugins.core.gui.GuiAction;
import xyz.gortex.gmcplugins.core.gui.GuiCloseEvent;
import xyz.gortex.gmcplugins.core.gui.GuiCloseReason;
import xyz.gortex.gmcplugins.core.gui.GuiDrag;
import xyz.gortex.gmcplugins.core.gui.GuiDragHandler;
import xyz.gortex.gmcplugins.core.gui.GuiElement;
import xyz.gortex.gmcplugins.core.gui.GuiInteraction;
import xyz.gortex.gmcplugins.core.gui.GuiResult;
import xyz.gortex.gmcplugins.core.gui.GuiScreen;
import xyz.gortex.gmcplugins.core.gui.GuiSession;
import xyz.gortex.gmcplugins.core.gui.GuiSubject;
import xyz.gortex.gmcplugins.core.gui.GuiUpdate;
import xyz.gortex.gmcplugins.core.gui.spi.GuiBackend;
import xyz.gortex.gmcplugins.core.gui.spi.GuiBackendResult;
import xyz.gortex.gmcplugins.core.gui.spi.GuiBackendSession;
import xyz.gortex.gmcplugins.core.gui.spi.GuiEventSink;
import xyz.gortex.gmcplugins.core.gui.spi.GuiPlatformClick;
import xyz.gortex.gmcplugins.core.gui.spi.GuiPlatformClose;
import xyz.gortex.gmcplugins.core.gui.spi.GuiPlatformDrag;
import xyz.gortex.gmcplugins.core.gui.spi.GuiView;
import xyz.gortex.gmcplugins.core.result.GCoreProblem;
import xyz.gortex.gmcplugins.core.scheduler.TaskDispatcher;
import xyz.gortex.gmcplugins.core.scheduler.TaskHandle;
import xyz.gortex.gmcplugins.core.scheduler.TaskStatus;

final class DefaultGuiSession implements GuiSession, GuiEventSink {
    private enum State { NEW, OPEN, CLOSED }

    private final UUID id = UUID.randomUUID();
    private final GuiSubject subject;
    private final DefaultGuiScope scope;
    private final DefaultGuiService service;
    private final TaskDispatcher dispatcher;
    private final GuiBackend backend;
    private final Executor actionExecutor;
    private final Consumer<GCoreProblem> diagnostics;
    private volatile GuiScreen screen;
    private volatile long revision;
    private volatile State state = State.NEW;
    private final Set<PendingOperation> pending =
            Collections.newSetFromMap(new ConcurrentHashMap<PendingOperation, Boolean>());
    private GuiBackendSession backendSession;
    private boolean closeNotified;

    DefaultGuiSession(
            GuiSubject subject,
            GuiScreen screen,
            DefaultGuiScope scope,
            DefaultGuiService service,
            TaskDispatcher dispatcher,
            GuiBackend backend,
            Executor actionExecutor,
            Consumer<GCoreProblem> diagnostics) {
        this.subject = Objects.requireNonNull(subject, "subject");
        this.screen = Objects.requireNonNull(screen, "screen");
        this.scope = Objects.requireNonNull(scope, "scope");
        this.service = Objects.requireNonNull(service, "service");
        this.dispatcher = Objects.requireNonNull(dispatcher, "dispatcher");
        this.backend = Objects.requireNonNull(backend, "backend");
        this.actionExecutor = Objects.requireNonNull(actionExecutor, "actionExecutor");
        this.diagnostics = Objects.requireNonNull(diagnostics, "diagnostics");
    }

    CompletionStage<GuiResult> openSession() {
        CompletableFuture<GuiResult> result = new CompletableFuture<GuiResult>();
        dispatch(() -> openOnEntity(result), () -> {
            forceClosed(GuiCloseReason.BACKEND);
            result.complete(backendFailure());
        }, () -> {
            forceClosed(GuiCloseReason.SCOPE_CLOSED);
            result.complete(scopeClosed());
        });
        return result;
    }

    void closeFromScope() {
        dispatch(
                () -> closeOnEntity(GuiCloseReason.SCOPE_CLOSED, true, null),
                () -> forceClosed(GuiCloseReason.SCOPE_CLOSED));
    }

    void abandon() {
        for (PendingOperation operation : new ArrayList<PendingOperation>(pending)) {
            if (operation.claim()) {
                pending.remove(operation);
                operation.abandoned.run();
            }
        }
        forceClosed(GuiCloseReason.SCOPE_CLOSED);
    }

    @Override public UUID id() { return id; }
    @Override public GuiSubject subject() { return subject; }
    @Override public GuiScreen screen() { return screen; }
    @Override public long revision() { return revision; }
    @Override public boolean open() { return state == State.OPEN; }

    @Override
    public CompletionStage<GuiResult> update(long expectedRevision, GuiScreen replacement) {
        GuiScreen checkedReplacement = Objects.requireNonNull(replacement, "replacement");
        CompletableFuture<GuiResult> result = new CompletableFuture<GuiResult>();
        dispatch(
                () -> result.complete(updateOnEntity(expectedRevision, checkedReplacement)),
                () -> result.complete(backendFailure()),
                () -> result.complete(sessionClosed()));
        return result;
    }

    @Override
    public CompletionStage<GuiResult> close() {
        if (state == State.CLOSED) {
            return CompletableFuture.completedFuture(GuiResult.closed(revision));
        }
        CompletableFuture<GuiResult> result = new CompletableFuture<GuiResult>();
        dispatch(
                () -> closeOnEntity(GuiCloseReason.PLUGIN, true, result),
                () -> {
                    forceClosed(GuiCloseReason.PLUGIN);
                    result.complete(backendFailure());
                },
                () -> {
                    forceClosed(GuiCloseReason.PLUGIN);
                    result.complete(GuiResult.closed(revision));
                });
        return result;
    }

    @Override
    public void click(GuiPlatformClick event) {
        GuiPlatformClick checkedEvent = Objects.requireNonNull(event, "event");
        dispatch(() -> clickOnEntity(checkedEvent), this::diagnoseBackendFailure, () -> { });
    }

    @Override
    public void drag(GuiPlatformDrag event) {
        GuiPlatformDrag checkedEvent = Objects.requireNonNull(event, "event");
        dispatch(() -> dragOnEntity(checkedEvent), this::diagnoseBackendFailure, () -> { });
    }

    @Override
    public void close(GuiPlatformClose event) {
        GuiPlatformClose checkedEvent = Objects.requireNonNull(event, "event");
        dispatch(() -> {
            synchronized (this) {
                if (state != State.OPEN || revision != checkedEvent.revision()) return;
            }
            closeOnEntity(checkedEvent.reason(), false, null);
        }, () -> forceClosed(checkedEvent.reason()));
    }

    private void openOnEntity(CompletableFuture<GuiResult> result) {
        synchronized (this) {
            if (state != State.NEW || scope.closed()) {
                forceClosed(GuiCloseReason.SCOPE_CLOSED);
                result.complete(scopeClosed());
                return;
            }
        }
        GuiBackendResult backendResult;
        try {
            backendResult = Objects.requireNonNull(
                    backend.open(view(screen, revision), this), "backend result");
        } catch (RuntimeException | LinkageError failure) {
            backendResult = GuiBackendResult.failed();
        }
        if (backendResult.status() != GuiBackendResult.Status.OPENED
                || !backendResult.session().isPresent()) {
            forceClosed(GuiCloseReason.BACKEND);
            result.complete(backendFailure());
            return;
        }
        synchronized (this) {
            if (scope.closed()) {
                safeBackendClose(backendResult.session().get());
                forceClosed(GuiCloseReason.SCOPE_CLOSED);
                result.complete(scopeClosed());
                return;
            }
            backendSession = backendResult.session().get();
            state = State.OPEN;
        }
        DefaultGuiSession previous = service.activate(this);
        if (previous != null && previous != this) {
            previous.closeOnEntity(GuiCloseReason.REPLACED, true, null);
        }
        result.complete(GuiResult.opened(this));
    }

    private synchronized GuiResult updateOnEntity(long expectedRevision, GuiScreen replacement) {
        if (state != State.OPEN) return sessionClosed();
        if (revision != expectedRevision) return staleRevision();
        long nextRevision = revision + 1L;
        GuiBackendResult backendResult;
        try {
            backendResult = Objects.requireNonNull(
                    backendSession.render(view(replacement, nextRevision)), "backend result");
        } catch (RuntimeException | LinkageError failure) {
            backendResult = GuiBackendResult.failed();
        }
        if (backendResult.status() != GuiBackendResult.Status.APPLIED) return backendFailure();
        screen = replacement;
        revision = nextRevision;
        return GuiResult.updated(revision);
    }

    private void clickOnEntity(GuiPlatformClick event) {
        GuiAction action;
        GuiInteraction interaction;
        synchronized (this) {
            if (state != State.OPEN || revision != event.revision()) return;
            GuiElement element = screen.elements().get(Integer.valueOf(event.slot()));
            if (element == null || !element.action().isPresent()) return;
            action = element.action().get();
            interaction = GuiInteraction.of(id, revision, subject, event.slot(), event.type());
        }
        startAction(interaction.revision(), () -> action.handle(interaction));
    }

    private void dragOnEntity(GuiPlatformDrag event) {
        GuiDragHandler handler;
        GuiDrag drag;
        synchronized (this) {
            if (state != State.OPEN || revision != event.revision()
                    || !screen.dragHandler().isPresent()) return;
            handler = screen.dragHandler().get();
            drag = GuiDrag.of(id, revision, subject, event.slots());
        }
        startAction(drag.revision(), () -> handler.handle(drag));
    }

    private void startAction(long expectedRevision, StageSupplier supplier) {
        try {
            actionExecutor.execute(() -> {
                CompletionStage<GuiUpdate> stage;
                try {
                    stage = supplier.get();
                } catch (Exception | LinkageError failure) {
                    diagnoseActionFailure();
                    return;
                }
                if (stage == null) {
                    diagnoseActionFailure();
                    return;
                }
                try {
                    stage.whenComplete((update, failure) -> {
                        if (failure != null || update == null) {
                            diagnoseActionFailure();
                            return;
                        }
                        dispatch(
                                () -> applyActionOnEntity(expectedRevision, update),
                                this::diagnoseBackendFailure,
                                () -> { });
                    });
                } catch (RuntimeException | LinkageError failure) {
                    diagnoseActionFailure();
                }
            });
        } catch (RuntimeException | LinkageError failure) {
            diagnoseActionFailure();
        }
    }

    private void applyActionOnEntity(long expectedRevision, GuiUpdate update) {
        synchronized (this) {
            if (state != State.OPEN || revision != expectedRevision) return;
        }
        if (update.type() == GuiUpdate.Type.REPLACE) {
            updateOnEntity(expectedRevision, update.screen().get());
        } else if (update.type() == GuiUpdate.Type.CLOSE) {
            closeOnEntity(GuiCloseReason.PLUGIN, true, null);
        }
    }

    private void closeOnEntity(
            GuiCloseReason reason,
            boolean closeBackend,
            CompletableFuture<GuiResult> result) {
        GuiBackendSession platformSession;
        GuiScreen finalScreen;
        long finalRevision;
        boolean wasOpen;
        synchronized (this) {
            if (state == State.CLOSED) {
                if (result != null) result.complete(GuiResult.closed(revision));
                return;
            }
            wasOpen = state == State.OPEN;
            state = State.CLOSED;
            platformSession = backendSession;
            backendSession = null;
            finalScreen = screen;
            finalRevision = revision;
        }
        boolean backendSucceeded = true;
        if (closeBackend && platformSession != null) {
            backendSucceeded = safeBackendClose(platformSession);
        }
        service.deactivate(this);
        scope.sessionClosed(this);
        if (wasOpen) notifyClosed(finalScreen, finalRevision, reason);
        if (result != null) {
            result.complete(backendSucceeded
                    ? GuiResult.closed(finalRevision)
                    : backendFailure());
        }
    }

    private void forceClosed(GuiCloseReason reason) {
        GuiScreen finalScreen;
        long finalRevision;
        boolean wasOpen;
        synchronized (this) {
            if (state == State.CLOSED) return;
            wasOpen = state == State.OPEN;
            state = State.CLOSED;
            backendSession = null;
            finalScreen = screen;
            finalRevision = revision;
        }
        service.deactivate(this);
        scope.sessionClosed(this);
        if (wasOpen) notifyClosed(finalScreen, finalRevision, reason);
    }

    private void notifyClosed(GuiScreen finalScreen, long finalRevision, GuiCloseReason reason) {
        synchronized (this) {
            if (closeNotified) return;
            closeNotified = true;
        }
        if (!finalScreen.closeHandler().isPresent()) return;
        try {
            finalScreen.closeHandler().get().handle(
                    GuiCloseEvent.of(id, finalRevision, subject, reason));
        } catch (RuntimeException | LinkageError failure) {
            diagnoseActionFailure();
        }
    }

    private boolean dispatch(Runnable task, Runnable rejected) {
        return dispatch(task, rejected, rejected);
    }

    private boolean dispatch(Runnable task, Runnable rejected, Runnable abandoned) {
        PendingOperation operation = new PendingOperation(abandoned);
        pending.add(operation);
        TaskHandle handle;
        try {
            handle = dispatcher.execute(execution -> {
                if (!operation.claim()) return;
                pending.remove(operation);
                task.run();
            });
        } catch (RuntimeException | LinkageError failure) {
            settleRejected(operation, rejected);
            return false;
        }
        TaskStatus status = handle.status();
        if (status == TaskStatus.REJECTED || status == TaskStatus.FAILED
                || status == TaskStatus.CANCELLED) {
            settleRejected(operation, rejected);
            return false;
        }
        return true;
    }

    private void settleRejected(PendingOperation operation, Runnable rejected) {
        operation.claim();
        pending.remove(operation);
        rejected.run();
    }

    private GuiView view(GuiScreen value, long valueRevision) {
        return GuiView.of(id, valueRevision, subject, value);
    }

    private static boolean safeBackendClose(GuiBackendSession session) {
        try {
            GuiBackendResult result = Objects.requireNonNull(session.close(), "backend result");
            return result.status() == GuiBackendResult.Status.CLOSED;
        } catch (RuntimeException | LinkageError failure) {
            return false;
        }
    }

    private void diagnoseActionFailure() {
        diagnose(GCoreProblem.of("GUI_ACTION_FAILED", "gcore.error.gui.action-failed")
                .withCorrelationId(UUID.randomUUID().toString()));
    }

    private void diagnoseBackendFailure() {
        diagnose(GCoreProblem.of("GUI_BACKEND_FAILED", "gcore.error.gui.backend-failed")
                .withCorrelationId(UUID.randomUUID().toString()));
    }

    private void diagnose(GCoreProblem problem) {
        try {
            diagnostics.accept(problem);
        } catch (RuntimeException ignored) {
        }
    }

    private static GuiResult scopeClosed() {
        return failure(GuiResult.Status.REJECTED,
                "GUI_SCOPE_CLOSED", "gcore.error.gui.scope-closed");
    }

    private static GuiResult backendFailure() {
        return failure(GuiResult.Status.FAILED,
                "GUI_BACKEND_FAILED", "gcore.error.gui.backend-failed");
    }

    private static GuiResult staleRevision() {
        return failure(GuiResult.Status.STALE,
                "GUI_STALE_REVISION", "gcore.error.gui.stale-revision");
    }

    private static GuiResult sessionClosed() {
        return failure(GuiResult.Status.REJECTED,
                "GUI_SESSION_CLOSED", "gcore.error.gui.session-closed");
    }

    private static GuiResult failure(GuiResult.Status status, String code, String messageKey) {
        return GuiResult.failure(status, GCoreProblem.of(code, messageKey));
    }

    @FunctionalInterface
    private interface StageSupplier {
        CompletionStage<GuiUpdate> get() throws Exception;
    }

    private static final class PendingOperation {
        private final Runnable abandoned;
        private final AtomicBoolean claimed = new AtomicBoolean();

        private PendingOperation(Runnable abandoned) {
            this.abandoned = abandoned;
        }

        private boolean claim() {
            return claimed.compareAndSet(false, true);
        }
    }
}
