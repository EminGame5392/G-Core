// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.Collections;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import xyz.gortex.gmcplugins.core.GCoreApi;
import xyz.gortex.gmcplugins.core.GCoreServiceKeys;
import xyz.gortex.gmcplugins.core.gui.GuiElement;
import xyz.gortex.gmcplugins.core.gui.GuiResult;
import xyz.gortex.gmcplugins.core.gui.GuiScope;
import xyz.gortex.gmcplugins.core.gui.GuiScreen;
import xyz.gortex.gmcplugins.core.gui.GuiSession;
import xyz.gortex.gmcplugins.core.gui.GuiSubject;
import xyz.gortex.gmcplugins.core.gui.GuiUpdate;
import xyz.gortex.gmcplugins.core.gui.ItemModel;
import xyz.gortex.gmcplugins.core.localization.LocalizedMessage;
import xyz.gortex.gmcplugins.core.localization.MessageArguments;
import xyz.gortex.gmcplugins.core.localization.MessageKey;
import xyz.gortex.gmcplugins.core.scheduler.EntityTarget;
import xyz.gortex.gmcplugins.core.scheduler.RegionTarget;
import xyz.gortex.gmcplugins.core.scheduler.SchedulerScope;
import xyz.gortex.gmcplugins.core.scheduler.TaskHandle;
import xyz.gortex.gmcplugins.core.scheduler.TaskStatus;
import xyz.gortex.gmcplugins.core.scheduler.TaskTarget;

class PhaseThreeVerticalSliceTest {
    @Test
    void bootstrapCoordinatesOwnershipRevisionAndScopeShutdown() {
        PhaseThreeHarness harness = PhaseThreeHarness.start();
        GCoreApi api = harness.api();
        try {
            assertTrue(harness.published());
            assertTrue(api.services().find(GCoreServiceKeys.SCHEDULER).isPresent());
            assertTrue(api.services().find(GCoreServiceKeys.GUI).isPresent());

            SchedulerScope tasks = api.services().require(GCoreServiceKeys.SCHEDULER)
                    .openScope("g-integration");
            AtomicInteger regionRuns = new AtomicInteger();
            RegionTarget region = RegionTarget.of(UUID.randomUUID(), 4, 7);
            tasks.region(region).execute(execution -> regionRuns.incrementAndGet());

            assertFalse(harness.scheduler().run(TaskTarget.region(
                    RegionTarget.of(UUID.randomUUID(), 4, 7))));
            assertEquals(0, regionRuns.get());
            assertTrue(harness.scheduler().run(TaskTarget.region(region)));
            assertEquals(1, regionRuns.get());

            UUID playerId = UUID.randomUUID();
            GuiSubject player = GuiSubject.of(playerId, "gortex");
            CompletableFuture<GuiUpdate> pending = new CompletableFuture<GuiUpdate>();
            AtomicInteger closeEvents = new AtomicInteger();
            GuiScope guiScope = api.services().require(GCoreServiceKeys.GUI)
                    .openScope("g-integration");
            CompletableFuture<GuiResult> opening = guiScope.open(
                    player,
                    screen("first", pending, closeEvents)).toCompletableFuture();

            assertFalse(harness.scheduler().run(TaskTarget.entity(
                    EntityTarget.of(UUID.randomUUID()))));
            assertFalse(opening.isDone());
            harness.scheduler().runAll(TaskTarget.entity(
                    EntityTarget.of(playerId)));
            GuiSession session = opening.join().session().get();
            assertTrue(session.open());

            harness.gui().click(0);
            harness.scheduler().runAll(TaskTarget.entity(
                    EntityTarget.of(playerId)));
            long captured = session.revision();
            CompletableFuture<GuiResult> direct = session.update(
                    captured,
                    screen("newer", CompletableFuture.completedFuture(
                            GuiUpdate.noChange()), closeEvents)).toCompletableFuture();
            harness.scheduler().runAll(TaskTarget.entity(
                    EntityTarget.of(playerId)));
            assertEquals(GuiResult.Status.UPDATED, direct.join().status());

            pending.complete(GuiUpdate.replace(screen(
                    "stale",
                    CompletableFuture.completedFuture(GuiUpdate.noChange()),
                    closeEvents)));
            harness.scheduler().runAll(TaskTarget.entity(
                    EntityTarget.of(playerId)));
            assertEquals("newer", session.screen().id());
            assertEquals(captured + 1L, session.revision());

            TaskHandle repeating = tasks.global().repeat(
                    Duration.ZERO, Duration.ofSeconds(1), execution -> { });
            tasks.close();
            guiScope.close();
            harness.scheduler().runAll(TaskTarget.entity(
                    EntityTarget.of(playerId)));

            assertEquals(TaskStatus.CANCELLED, repeating.status());
            assertFalse(session.open());
            assertEquals(1, harness.gui().closeCount());
            assertEquals(1, closeEvents.get());
        } finally {
            harness.close();
        }

        assertFalse(harness.published());
        assertFalse(api.services().find(GCoreServiceKeys.GUI).isPresent());
        assertFalse(api.services().find(GCoreServiceKeys.SCHEDULER).isPresent());
    }

    @Test
    void bootstrapShutdownFinishesGuiWorkLeftInEntityQueue() {
        PhaseThreeHarness harness = PhaseThreeHarness.start();
        GCoreApi api = harness.api();
        UUID openedPlayer = UUID.randomUUID();
        AtomicInteger closeEvents = new AtomicInteger();
        GuiScope guiScope = api.services().require(GCoreServiceKeys.GUI).openScope("g-integration");
        CompletableFuture<GuiResult> opened = guiScope.open(
                GuiSubject.of(openedPlayer, "gortex"),
                screen("open", CompletableFuture.completedFuture(GuiUpdate.noChange()), closeEvents))
                .toCompletableFuture();
        harness.scheduler().runAll(TaskTarget.entity(EntityTarget.of(openedPlayer)));
        GuiSession session = opened.join().session().get();
        CompletableFuture<GuiResult> queuedOpen = guiScope.open(
                GuiSubject.of(UUID.randomUUID(), "pending"),
                screen("queued", CompletableFuture.completedFuture(GuiUpdate.noChange()), closeEvents))
                .toCompletableFuture();

        harness.close();

        assertFalse(session.open());
        assertEquals(1, closeEvents.get());
        assertTrue(queuedOpen.isDone());
        assertEquals(GuiResult.Status.REJECTED, queuedOpen.join().status());
        assertFalse(harness.published());
    }

    private static GuiScreen screen(
            String id,
            CompletableFuture<GuiUpdate> actionResult,
            AtomicInteger closeEvents) {
        LocalizedMessage title = LocalizedMessage.of(
                MessageKey.of("g-integration", "gui." + id), MessageArguments.empty());
        ItemModel item = ItemModel.of(
                "minecraft:stone", 1, title, Collections.emptyList(), false, null);
        return GuiScreen.of(
                id,
                9,
                title,
                Collections.singletonMap(
                        Integer.valueOf(0),
                        GuiElement.of(item, interaction -> actionResult)),
                null,
                event -> closeEvents.incrementAndGet());
    }
}
