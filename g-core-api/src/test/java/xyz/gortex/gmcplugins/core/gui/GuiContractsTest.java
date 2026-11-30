// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import org.junit.jupiter.api.Test;
import xyz.gortex.gmcplugins.core.localization.LocalizedMessage;
import xyz.gortex.gmcplugins.core.localization.MessageArguments;
import xyz.gortex.gmcplugins.core.localization.MessageKey;

class GuiContractsTest {
    @Test
    void screenRejectsSlotOutsideInventory() {
        Map<Integer, GuiElement> slots = new HashMap<Integer, GuiElement>();
        slots.put(Integer.valueOf(9), element());

        assertThrows(IllegalArgumentException.class,
                () -> GuiScreen.of("menu", 9, title(), slots, null, null));
    }

    @Test
    void screenAndItemDefensivelyCopyCollections() {
        List<LocalizedMessage> lore = new ArrayList<LocalizedMessage>();
        lore.add(title());
        ItemModel item = ItemModel.of(
                "minecraft:stone", 1, title(), lore, true, Integer.valueOf(12));
        Map<Integer, GuiElement> slots = new HashMap<Integer, GuiElement>();
        slots.put(Integer.valueOf(0), GuiElement.of(item, null));
        GuiScreen screen = GuiScreen.of("menu", 9, title(), slots, null, null);

        lore.clear();
        slots.clear();

        assertEquals(1, item.lore().size());
        assertEquals(1, screen.elements().size());
        assertThrows(UnsupportedOperationException.class,
                () -> screen.elements().put(Integer.valueOf(1), element()));
    }

    @Test
    void itemAndScreenValidationFailEarly() {
        assertThrows(IllegalArgumentException.class,
                () -> ItemModel.of("STONE", 1, null,
                        Collections.<LocalizedMessage>emptyList(), false, null));
        assertThrows(IllegalArgumentException.class,
                () -> ItemModel.of("minecraft:stone", 0, null,
                        Collections.<LocalizedMessage>emptyList(), false, null));
        assertThrows(IllegalArgumentException.class,
                () -> GuiScreen.of("menu", 10, title(),
                        Collections.<Integer, GuiElement>emptyMap(), null, null));
    }

    @Test
    void resultAndUpdateExposeOnlyTheirMatchingPayload() {
        GuiScreen replacement = GuiScreen.of("next", 9, title(),
                Collections.<Integer, GuiElement>emptyMap(), null, null);
        GuiUpdate update = GuiUpdate.replace(replacement);
        GuiResult stale = GuiResult.failure(
                GuiResult.Status.STALE,
                xyz.gortex.gmcplugins.core.result.GCoreProblem.of(
                        "GUI_STALE_REVISION", "gcore.error.gui.stale"));

        assertEquals(GuiUpdate.Type.REPLACE, update.type());
        assertEquals(replacement, update.screen().get());
        assertEquals(GuiResult.Status.STALE, stale.status());
        assertFalse(stale.session().isPresent());
        assertEquals("GUI_STALE_REVISION", stale.problem().get().code());
    }

    @Test
    void interactionModelsRetainCapturedSessionState() {
        UUID sessionId = UUID.randomUUID();
        GuiSubject subject = GuiSubject.of(UUID.randomUUID(), " Alice ");
        GuiInteraction click = GuiInteraction.of(
                sessionId, 3L, subject, 4, GuiClickType.SHIFT_LEFT);
        Set<Integer> dragged = new java.util.LinkedHashSet<Integer>();
        dragged.add(Integer.valueOf(1));
        dragged.add(Integer.valueOf(2));
        GuiDrag drag = GuiDrag.of(sessionId, 3L, subject, dragged);
        GuiCloseEvent close = GuiCloseEvent.of(
                sessionId, 3L, subject, GuiCloseReason.REPLACED);
        dragged.clear();

        assertEquals("Alice", subject.name());
        assertEquals(sessionId, click.sessionId());
        assertEquals(3L, click.revision());
        assertEquals(subject, click.subject());
        assertEquals(4, click.slot());
        assertEquals(GuiClickType.SHIFT_LEFT, click.type());
        assertEquals(2, drag.slots().size());
        assertEquals(GuiCloseReason.REPLACED, close.reason());
        assertEquals(subject.playerId(), close.subject().playerId());
        assertThrows(UnsupportedOperationException.class,
                () -> drag.slots().add(Integer.valueOf(3)));
    }

    @Test
    void resultFactoriesKeepSuccessAndFailurePayloadsSeparate() {
        StubSession session = new StubSession();
        GuiResult opened = GuiResult.opened(session);
        GuiResult updated = GuiResult.updated(2L);
        GuiResult closed = GuiResult.closed(3L);

        assertTrue(opened.successful());
        assertEquals(session, opened.session().get());
        assertEquals(1L, opened.revision().getAsLong());
        assertEquals(2L, updated.revision().getAsLong());
        assertEquals(3L, closed.revision().getAsLong());
        assertFalse(closed.problem().isPresent());
        assertThrows(IllegalArgumentException.class,
                () -> GuiResult.failure(GuiResult.Status.OPENED,
                        xyz.gortex.gmcplugins.core.result.GCoreProblem.of(
                                "GUI_FAILED", "gcore.error.gui")));
    }

    @Test
    void optionalPresentationAndHandlersAreExplicit() {
        GuiAction action = interaction -> CompletableFuture.completedFuture(GuiUpdate.noChange());
        GuiDragHandler drag = value -> CompletableFuture.completedFuture(GuiUpdate.close());
        GuiCloseHandler close = value -> { };
        ItemModel item = ItemModel.of(
                "minecraft:diamond", 2, title(), Collections.singletonList(title()),
                true, Integer.valueOf(7));
        GuiScreen screen = GuiScreen.of(
                "menu", 9, title(),
                Collections.singletonMap(Integer.valueOf(0), GuiElement.of(item, action)),
                drag, close);

        assertEquals("minecraft:diamond", item.material());
        assertEquals(2, item.amount());
        assertTrue(item.displayName().isPresent());
        assertTrue(item.glint());
        assertEquals(7, item.customModelData().getAsInt());
        assertTrue(screen.elements().get(Integer.valueOf(0)).action().isPresent());
        assertTrue(screen.dragHandler().isPresent());
        assertTrue(screen.closeHandler().isPresent());
    }

    private static GuiElement element() {
        return GuiElement.of(ItemModel.of(
                "minecraft:stone", 1, null,
                Collections.<LocalizedMessage>emptyList(), false, null), null);
    }

    private static LocalizedMessage title() {
        return LocalizedMessage.of(
                MessageKey.of("g-test", "menu.title"), MessageArguments.empty());
    }

    private static final class StubSession implements GuiSession {
        private final UUID id = UUID.randomUUID();
        private final GuiSubject subject = GuiSubject.of(UUID.randomUUID(), "Alice");
        private final GuiScreen screen = GuiScreen.of(
                "menu", 9, title(), Collections.<Integer, GuiElement>emptyMap(), null, null);

        @Override public UUID id() { return id; }
        @Override public GuiSubject subject() { return subject; }
        @Override public GuiScreen screen() { return screen; }
        @Override public long revision() { return 1L; }
        @Override public boolean open() { return true; }
        @Override public CompletionStage<GuiResult> update(
                long expectedRevision, GuiScreen replacement) {
            return CompletableFuture.completedFuture(GuiResult.updated(2L));
        }
        @Override public CompletionStage<GuiResult> close() {
            return CompletableFuture.completedFuture(GuiResult.closed(1L));
        }
    }
}
