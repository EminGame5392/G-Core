// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.gui.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import xyz.gortex.gmcplugins.core.gui.GuiClickType;
import xyz.gortex.gmcplugins.core.gui.GuiCloseReason;
import xyz.gortex.gmcplugins.core.gui.GuiResult;
import xyz.gortex.gmcplugins.core.gui.GuiScope;
import xyz.gortex.gmcplugins.core.gui.GuiScreen;
import xyz.gortex.gmcplugins.core.gui.GuiSession;
import xyz.gortex.gmcplugins.core.gui.GuiSubject;
import xyz.gortex.gmcplugins.core.gui.GuiUpdate;
import xyz.gortex.gmcplugins.core.result.GCoreProblem;
import xyz.gortex.gmcplugins.core.scheduler.TaskTarget;

class DefaultGuiServiceTest {
    @Test
    void asyncResultCannotOverwriteNewerRevision() {
        Fixture fixture = new Fixture();
        CompletableFuture<GuiUpdate> pending = new CompletableFuture<GuiUpdate>();
        GuiSession session = fixture.open(GuiTestHarness.screen(
                "first", interaction -> pending, null, null));
        long captured = session.revision();

        fixture.backend.session(0).click(0, GuiClickType.LEFT);
        fixture.scheduler.runAll();
        fixture.executor.runAll();
        CompletionStage<GuiResult> update = session.update(
                captured, GuiTestHarness.screen("newer"));
        fixture.scheduler.runAll();
        assertEquals(GuiResult.Status.UPDATED, update.toCompletableFuture().join().status());

        pending.complete(GuiUpdate.replace(GuiTestHarness.screen("stale")));
        fixture.scheduler.runAll();

        assertEquals("newer", session.screen().id());
        assertEquals(captured + 1L, session.revision());
        assertEquals(1, fixture.backend.session(0).renderCount());
    }

    @Test
    void newerSessionReplacesPreviousSessionForSamePlayerOnEntityDispatcher() {
        Fixture fixture = new Fixture();
        AtomicInteger firstClosed = new AtomicInteger();
        GuiSubject player = fixture.subject;
        GuiScope firstScope = fixture.service.openScope("g-first");
        CompletionStage<GuiResult> firstOpen = firstScope.open(player, GuiTestHarness.screen(
                "first", null, null, event -> {
                    assertEquals(GuiCloseReason.REPLACED, event.reason());
                    firstClosed.incrementAndGet();
                }));
        fixture.scheduler.runAll();
        GuiSession first = firstOpen.toCompletableFuture().join().session().get();
        CompletionStage<GuiResult> secondOpen = fixture.service.openScope("g-second")
                .open(player, GuiTestHarness.screen("second"));

        fixture.scheduler.runAll();
        GuiSession second = secondOpen.toCompletableFuture().join().session().get();

        assertFalse(first.open());
        assertTrue(second.open());
        assertEquals(1, firstClosed.get());
        assertEquals(1, fixture.backend.session(0).closeCount());
        for (TaskTarget target : fixture.scheduler.submittedTargets()) {
            assertEquals(TaskTarget.Type.ENTITY, target.type());
            assertEquals(player.playerId(), target.entity().get().entityId());
        }
    }

    @Test
    void normalizedClicksAndDragRunConsumerHandlersWithoutChangingRevision() {
        Fixture fixture = new Fixture();
        AtomicInteger clicks = new AtomicInteger();
        AtomicInteger drags = new AtomicInteger();
        GuiSession session = fixture.open(GuiTestHarness.screen(
                "actions",
                interaction -> {
                    clicks.incrementAndGet();
                    return CompletableFuture.completedFuture(GuiUpdate.noChange());
                },
                drag -> {
                    assertEquals(Arrays.asList(1, 2), new ArrayList<Integer>(drag.slots()));
                    drags.incrementAndGet();
                    return CompletableFuture.completedFuture(GuiUpdate.noChange());
                },
                null));

        fixture.backend.session(0).click(0, GuiClickType.SHIFT_LEFT);
        fixture.backend.session(0).click(0, GuiClickType.DOUBLE_CLICK);
        fixture.backend.session(0).click(0, GuiClickType.DROP);
        fixture.backend.session(0).drag(1, 2);
        fixture.scheduler.runAll();
        fixture.executor.runAll();
        fixture.scheduler.runAll();

        assertEquals(3, clicks.get());
        assertEquals(1, drags.get());
        assertEquals(0L, session.revision());
    }

    @Test
    void platformCloseAndScopeCloseNotifyOnce() {
        Fixture fixture = new Fixture();
        AtomicInteger closed = new AtomicInteger();
        GuiScope scope = fixture.service.openScope("g-test");
        CompletionStage<GuiResult> opened = scope.open(fixture.subject, GuiTestHarness.screen(
                "close", null, null, event -> closed.incrementAndGet()));
        fixture.scheduler.runAll();
        GuiSession session = opened.toCompletableFuture().join().session().get();

        fixture.backend.session(0).closeFromPlatform(GuiCloseReason.PLAYER);
        fixture.backend.session(0).closeFromPlatform(GuiCloseReason.PLAYER);
        fixture.scheduler.runAll();
        scope.close();
        fixture.scheduler.runAll();

        assertFalse(session.open());
        assertEquals(1, closed.get());
        assertEquals(0, fixture.backend.session(0).closeCount());
        assertTrue(scope.closed());
    }

    @Test
    void backendFailuresAndStaleDirectUpdatesDoNotMutateSession() {
        Fixture fixture = new Fixture();
        fixture.backend.failOpen = true;
        CompletionStage<GuiResult> failedOpen = fixture.service.openScope("g-failed")
                .open(fixture.subject, GuiTestHarness.screen("failed"));
        fixture.scheduler.runAll();
        assertEquals(GuiResult.Status.FAILED, failedOpen.toCompletableFuture().join().status());
        assertEquals("GUI_BACKEND_FAILED",
                failedOpen.toCompletableFuture().join().problem().get().code());

        fixture.backend.failOpen = false;
        GuiSession session = fixture.open(GuiTestHarness.screen("open"));
        CompletionStage<GuiResult> stale = session.update(9L, GuiTestHarness.screen("stale"));
        fixture.scheduler.runAll();
        assertEquals(GuiResult.Status.STALE, stale.toCompletableFuture().join().status());
        assertEquals(0, fixture.backend.session(0).renderCount());

        fixture.backend.failRender = true;
        CompletionStage<GuiResult> failedUpdate =
                session.update(0L, GuiTestHarness.screen("replacement"));
        fixture.scheduler.runAll();
        assertEquals(GuiResult.Status.FAILED,
                failedUpdate.toCompletableFuture().join().status());
        assertEquals("open", session.screen().id());
        assertEquals(0L, session.revision());
    }

    @Test
    void nullAndFailedActionStagesAreDiagnosedWithoutMutatingScreen() {
        Fixture fixture = new Fixture();
        GuiSession nullStage = fixture.open(GuiTestHarness.screen(
                "null-stage", interaction -> null, null, null));
        fixture.backend.session(0).click(0, GuiClickType.LEFT);
        fixture.scheduler.runAll();
        fixture.executor.runAll();
        fixture.scheduler.runAll();

        CompletableFuture<GuiUpdate> failed = new CompletableFuture<GuiUpdate>();
        failed.completeExceptionally(new IllegalStateException("consumer failed"));
        CompletionStage<GuiResult> replaced = nullStage.update(
                0L,
                GuiTestHarness.screen("failed-stage", interaction -> failed, null, null));
        fixture.scheduler.runAll();
        assertEquals(GuiResult.Status.UPDATED, replaced.toCompletableFuture().join().status());
        fixture.backend.session(0).click(0, GuiClickType.RIGHT);
        fixture.scheduler.runAll();
        fixture.executor.runAll();
        fixture.scheduler.runAll();

        assertEquals("failed-stage", nullStage.screen().id());
        assertEquals(2, fixture.diagnostics.size());
        assertEquals("GUI_ACTION_FAILED", fixture.diagnostics.get(0).code());
        assertTrue(fixture.diagnostics.get(0).correlationId().isPresent());
    }

    @Test
    void explicitCloseIsIdempotentAndClosedScopeRejectsNewSessions() {
        Fixture fixture = new Fixture();
        AtomicInteger closed = new AtomicInteger();
        GuiScope scope = fixture.service.openScope("g-close");
        assertEquals("g-close", scope.ownerId());
        CompletionStage<GuiResult> opening = scope.open(fixture.subject, GuiTestHarness.screen(
                "close", null, null, event -> closed.incrementAndGet()));
        fixture.scheduler.runAll();
        GuiSession session = opening.toCompletableFuture().join().session().get();
        assertNotNull(session.id());

        CompletionStage<GuiResult> closing = session.close();
        fixture.scheduler.runAll();

        assertEquals(GuiResult.Status.CLOSED, closing.toCompletableFuture().join().status());
        assertEquals(GuiResult.Status.CLOSED,
                session.close().toCompletableFuture().join().status());
        assertEquals(1, fixture.backend.session(0).closeCount());
        assertEquals(1, closed.get());
        CompletionStage<GuiResult> update =
                session.update(session.revision(), GuiTestHarness.screen("too-late"));
        fixture.scheduler.runAll();
        assertEquals(GuiResult.Status.REJECTED, update.toCompletableFuture().join().status());
        assertEquals("GUI_SESSION_CLOSED", update.toCompletableFuture().join().problem().get().code());

        scope.close();
        scope.close();
        GuiResult rejected = scope.open(fixture.subject, GuiTestHarness.screen("rejected"))
                .toCompletableFuture().join();
        assertEquals(GuiResult.Status.REJECTED, rejected.status());
        assertEquals("GUI_SCOPE_CLOSED", rejected.problem().get().code());
    }

    @Test
    void scopeCloseUsesEntityDispatcherAndClosesBackend() {
        Fixture fixture = new Fixture();
        List<GuiCloseReason> reasons = new ArrayList<GuiCloseReason>();
        GuiScope scope = fixture.service.openScope("g-scope");
        CompletionStage<GuiResult> opening = scope.open(fixture.subject, GuiTestHarness.screen(
                "scope", null, null, event -> reasons.add(event.reason())));
        fixture.scheduler.runAll();
        GuiSession session = opening.toCompletableFuture().join().session().get();

        scope.close();
        assertTrue(session.open());
        fixture.scheduler.runAll();

        assertFalse(session.open());
        assertEquals(Arrays.asList(GuiCloseReason.SCOPE_CLOSED), reasons);
        assertEquals(1, fixture.backend.session(0).closeCount());
    }

    @Test
    void closeActionAndBackendCloseFailureRemainDeterministic() {
        Fixture fixture = new Fixture();
        GuiSession actionSession = fixture.open(GuiTestHarness.screen(
                "action-close",
                interaction -> CompletableFuture.completedFuture(GuiUpdate.close()),
                null,
                null));
        fixture.backend.session(0).click(0, GuiClickType.CONTROL_DROP);
        fixture.scheduler.runAll();
        fixture.executor.runAll();
        fixture.scheduler.runAll();
        assertFalse(actionSession.open());
        assertEquals(1, fixture.backend.session(0).closeCount());

        GuiSession failedClose = fixture.open(GuiTestHarness.screen("failed-close"));
        fixture.backend.failClose = true;
        CompletionStage<GuiResult> closing = failedClose.close();
        fixture.scheduler.runAll();
        assertEquals(GuiResult.Status.FAILED, closing.toCompletableFuture().join().status());
        assertFalse(failedClose.open());
    }

    @Test
    void platformAndDispatchExceptionsBecomeStableFailures() {
        Fixture openFailure = new Fixture();
        openFailure.backend.throwOnOpen = true;
        CompletionStage<GuiResult> opening = openFailure.service.openScope("g-open")
                .open(openFailure.subject, GuiTestHarness.screen("open-failure"));
        openFailure.scheduler.runAll();
        assertEquals(GuiResult.Status.FAILED, opening.toCompletableFuture().join().status());

        Fixture renderFailure = new Fixture();
        GuiSession session = renderFailure.open(GuiTestHarness.screen("render-open"));
        renderFailure.backend.throwOnRender = true;
        CompletionStage<GuiResult> rendering =
                session.update(0L, GuiTestHarness.screen("render-failure"));
        renderFailure.scheduler.runAll();
        assertEquals(GuiResult.Status.FAILED, rendering.toCompletableFuture().join().status());

        Fixture rejected = new Fixture();
        rejected.scheduler.rejectSubmissions = true;
        CompletionStage<GuiResult> rejectedOpen = rejected.service.openScope("g-rejected")
                .open(rejected.subject, GuiTestHarness.screen("rejected-open"));
        assertEquals(GuiResult.Status.FAILED, rejectedOpen.toCompletableFuture().join().status());

        Fixture thrown = new Fixture();
        thrown.scheduler.throwOnSubmit = true;
        CompletionStage<GuiResult> thrownOpen = thrown.service.openScope("g-thrown")
                .open(thrown.subject, GuiTestHarness.screen("thrown-open"));
        assertEquals(GuiResult.Status.FAILED, thrownOpen.toCompletableFuture().join().status());
    }

    @Test
    void consumerAndExecutorExceptionsAreContained() {
        Fixture fixture = new Fixture();
        GuiSession session = fixture.open(GuiTestHarness.screen(
                "throws",
                interaction -> {
                    throw new IllegalStateException("consumer failed");
                },
                null,
                event -> {
                    throw new IllegalStateException("close listener failed");
                }));
        fixture.backend.session(0).click(0, GuiClickType.LEFT);
        fixture.scheduler.runAll();
        fixture.executor.runAll();

        fixture.executor.reject = true;
        fixture.backend.session(0).click(0, GuiClickType.RIGHT);
        fixture.scheduler.runAll();
        fixture.executor.reject = false;
        CompletionStage<GuiResult> closing = session.close();
        fixture.scheduler.runAll();

        assertEquals(GuiResult.Status.CLOSED, closing.toCompletableFuture().join().status());
        assertEquals(3, fixture.diagnostics.size());
        for (GCoreProblem problem : fixture.diagnostics) {
            assertEquals("GUI_ACTION_FAILED", problem.code());
        }
    }

    @Test
    void closeCompletesWhenEntityDispatcherThrows() {
        Fixture fixture = new Fixture();
        GuiSession session = fixture.open(GuiTestHarness.screen("dispatcher-close"));
        fixture.scheduler.throwOnSubmit = true;

        GuiResult result = session.close().toCompletableFuture().join();

        assertEquals(GuiResult.Status.FAILED, result.status());
        assertFalse(session.open());
    }

    private static final class Fixture {
        private final GuiTestHarness.FakeSchedulerService scheduler =
                new GuiTestHarness.FakeSchedulerService();
        private final GuiTestHarness.FakeGuiBackend backend =
                new GuiTestHarness.FakeGuiBackend();
        private final GuiTestHarness.QueuedExecutor executor =
                new GuiTestHarness.QueuedExecutor();
        private final List<GCoreProblem> diagnostics = new ArrayList<GCoreProblem>();
        private final DefaultGuiService service =
                new DefaultGuiService(scheduler, backend, executor, diagnostics::add);
        private final GuiSubject subject = GuiSubject.of(UUID.randomUUID(), "gortex");

        private GuiSession open(GuiScreen screen) {
            CompletionStage<GuiResult> pending =
                    service.openScope("g-test").open(subject, screen);
            scheduler.runAll();
            GuiResult result = pending.toCompletableFuture().join();
            assertEquals(GuiResult.Status.OPENED, result.status());
            return result.session().get();
        }
    }
}
