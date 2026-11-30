// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.paper.internal.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.event.Event;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import xyz.gortex.gmcplugins.core.gui.GuiClickType;
import xyz.gortex.gmcplugins.core.gui.GuiCloseReason;
import xyz.gortex.gmcplugins.core.gui.ItemModel;
import xyz.gortex.gmcplugins.core.gui.spi.GuiBackendResult;
import xyz.gortex.gmcplugins.core.gui.spi.GuiBackendSession;
import xyz.gortex.gmcplugins.core.gui.spi.GuiEventSink;
import xyz.gortex.gmcplugins.core.gui.spi.GuiPlatformClick;
import xyz.gortex.gmcplugins.core.gui.spi.GuiPlatformClose;
import xyz.gortex.gmcplugins.core.gui.spi.GuiPlatformDrag;
import xyz.gortex.gmcplugins.core.paper.internal.Fakes;
import xyz.gortex.gmcplugins.core.paper.internal.TestText;
import xyz.gortex.gmcplugins.core.paper.internal.text.Locales;
import xyz.gortex.gmcplugins.core.paper.internal.text.PaperText;

class PaperGuiBackendTest {
    private final GuiFixture fixture = new GuiFixture();
    private final PaperGuiBackend backend = fixture.backend();
    private final GuiInventoryListener listener =
            new GuiInventoryListener(backend, (message, failure) -> fixture.failures.add(message));

    @BeforeAll
    static void bukkit() {
        GuiFixture.installBukkit();
    }

    @Test
    void openCreatesHolderInventoryWithRenderedItems() {
        GuiFixture.FakePlayer player = fixture.player();
        GuiEventSink sink = GuiFixture.sink();
        GuiBackendResult result = backend.open(GuiFixture.view(UUID.randomUUID(), 1L, player, "menu", 27), sink);

        assertEquals(GuiBackendResult.Status.OPENED, result.status());
        Inventory inventory = fixture.created.get(0);
        assertEquals(Arrays.asList(inventory.getHolder(), Integer.valueOf(27), "§fmenu"),
                Arrays.asList(Fakes.calls(fixture.server, "createInventory").get(0).args));
        GuiInventoryHolder holder = backend.holder(inventory);
        assertSame(inventory, holder.getInventory());
        assertEquals(Integer.valueOf(0), Fakes.calls(inventory, "setItem").get(0).arg(0));
        assertEquals(1, backend.openSessions());
        assertNull(backend.holder(null));
        assertNull(backend.holder(GuiFixture.inventory(null, 9)));
    }

    @Test
    void offlineRefusedAndFailingOpensAreReported() {
        GuiFixture.FakePlayer offline = fixture.player();
        offline.online = false;
        assertEquals(GuiBackendResult.Status.UNAVAILABLE, backend.open(
                GuiFixture.view(UUID.randomUUID(), 1L, offline, "menu", 9), GuiFixture.sink()).status());

        GuiFixture.FakePlayer refusing = fixture.player();
        refusing.refuseOpen = true;
        assertEquals(GuiBackendResult.Status.UNAVAILABLE, backend.open(
                GuiFixture.view(UUID.randomUUID(), 1L, refusing, "menu", 9), GuiFixture.sink()).status());

        fixture.createFailure = new IllegalStateException("async");
        assertEquals(GuiBackendResult.Status.FAILED, backend.open(
                GuiFixture.view(UUID.randomUUID(), 1L, fixture.player(), "menu", 9), GuiFixture.sink()).status());
        assertEquals(Collections.singletonList("G-Core GUI open failed"), fixture.failures);
        assertEquals(0, backend.openSessions());
    }

    @Test
    void renderUpdatesInPlaceOrReopensWhenTitleOrSizeChanges() {
        GuiFixture.FakePlayer player = fixture.player();
        UUID session = UUID.randomUUID();
        GuiEventSink sink = GuiFixture.sink();
        GuiBackendSession opened = backend.open(GuiFixture.view(session, 1L, player, "menu", 9), sink)
                .session().get();
        GuiInventoryHolder first = backend.holder(fixture.created.get(0));

        assertEquals(GuiBackendResult.Status.APPLIED,
                opened.render(GuiFixture.view(session, 2L, player, "menu", 9)).status());
        assertEquals(2L, first.revision());
        assertEquals(2, Fakes.calls(fixture.created.get(0), "clear").size());
        assertEquals(1, fixture.created.size());

        InventoryView old = player.view;
        assertEquals(GuiBackendResult.Status.APPLIED,
                opened.render(GuiFixture.view(session, 3L, player, "menu", 18)).status());
        GuiInventoryHolder second = backend.holder(fixture.created.get(1));
        assertNotSame(first, second);
        assertTrue(first.superseded());
        listener.onClose(new InventoryCloseEvent(old));
        assertTrue(Fakes.calls(sink, "close").isEmpty());
        assertEquals(1, backend.openSessions());

        player.refuseOpen = true;
        assertEquals(GuiBackendResult.Status.CLOSED,
                opened.render(GuiFixture.view(session, 4L, player, "other", 18)).status());
        assertEquals(0, backend.openSessions());
        assertEquals(GuiBackendResult.Status.CLOSED,
                opened.render(GuiFixture.view(session, 5L, player, "menu", 18)).status());
    }

    @Test
    void renderFailsSafelyForOfflinePlayersAndRenderErrors() {
        GuiFixture.FakePlayer player = fixture.player();
        UUID session = UUID.randomUUID();
        GuiBackendSession opened = backend.open(GuiFixture.view(session, 1L, player, "menu", 9),
                GuiFixture.sink()).session().get();
        fixture.createFailure = new IllegalStateException("broken");
        assertEquals(GuiBackendResult.Status.FAILED,
                opened.render(GuiFixture.view(session, 2L, player, "other", 9)).status());
        assertEquals(Collections.singletonList("G-Core GUI render failed"), fixture.failures);

        player.online = false;
        assertEquals(GuiBackendResult.Status.CLOSED,
                opened.render(GuiFixture.view(session, 3L, player, "menu", 9)).status());
    }

    @Test
    void sessionCloseClosesOnlyItsOwnInventory() {
        GuiFixture.FakePlayer player = fixture.player();
        GuiEventSink sink = GuiFixture.sink();
        GuiBackendSession opened = backend.open(GuiFixture.view(UUID.randomUUID(), 1L, player, "menu", 9), sink)
                .session().get();
        InventoryView view = player.view;

        assertEquals(GuiBackendResult.Status.CLOSED, opened.close().status());
        assertEquals(1, Fakes.calls(player.player, "closeInventory").size());
        listener.onClose(new InventoryCloseEvent(view));
        assertTrue(Fakes.calls(sink, "close").isEmpty());
        assertEquals(GuiBackendResult.Status.CLOSED, opened.close().status());
        assertEquals(1, Fakes.calls(player.player, "closeInventory").size());
    }

    @Test
    void clicksAreCancelledAndOnlyTopSlotsReachTheRuntime() {
        GuiFixture.FakePlayer player = fixture.player();
        GuiEventSink sink = GuiFixture.sink();
        backend.open(GuiFixture.view(UUID.randomUUID(), 7L, player, "menu", 9), sink);
        InventoryView view = player.view;

        InventoryClickEvent top = click(view, 4, ClickType.SHIFT_LEFT);
        listener.onClick(top);
        assertTrue(top.isCancelled());
        assertEquals(Event.Result.DENY, top.getResult());
        GuiPlatformClick reported = Fakes.calls(sink, "click").get(0).arg(0);
        assertEquals(Arrays.asList(7L, 4, GuiClickType.SHIFT_LEFT),
                Arrays.asList(reported.revision(), reported.slot(), reported.type()));

        InventoryClickEvent bottom = click(view, 20, ClickType.LEFT);
        listener.onClick(bottom);
        assertTrue(bottom.isCancelled());
        assertEquals(1, Fakes.calls(sink, "click").size());

        bottom.setCancelled(false);
        listener.keepClickCancelled(bottom);
        assertTrue(bottom.isCancelled());

        InventoryClickEvent foreign = click(new GuiFixture.TestView(GuiFixture.inventory(null, 9),
                player.bottom, player), 1, ClickType.LEFT);
        listener.onClick(foreign);
        listener.keepClickCancelled(foreign);
        assertFalse(foreign.isCancelled());
    }

    @Test
    void dragsReportSortedTopSlotsOnly() {
        GuiFixture.FakePlayer player = fixture.player();
        GuiEventSink sink = GuiFixture.sink();
        backend.open(GuiFixture.view(UUID.randomUUID(), 3L, player, "menu", 9), sink);

        InventoryDragEvent mixed = drag(player.view, 8, 30, 2);
        listener.onDrag(mixed);
        assertTrue(mixed.isCancelled());
        GuiPlatformDrag reported = Fakes.calls(sink, "drag").get(0).arg(0);
        assertEquals(new LinkedHashSet<Integer>(Arrays.asList(2, 8)), reported.slots());
        assertEquals(Arrays.asList(2, 8), new java.util.ArrayList<Integer>(reported.slots()));

        InventoryDragEvent bottomOnly = drag(player.view, 30);
        listener.onDrag(bottomOnly);
        assertTrue(bottomOnly.isCancelled());
        assertEquals(1, Fakes.calls(sink, "drag").size());

        bottomOnly.setCancelled(false);
        listener.keepDragCancelled(bottomOnly);
        assertTrue(bottomOnly.isCancelled());

        InventoryDragEvent foreign = drag(new GuiFixture.TestView(GuiFixture.inventory(null, 9),
                player.bottom, player), 1);
        listener.onDrag(foreign);
        listener.keepDragCancelled(foreign);
        assertFalse(foreign.isCancelled());
    }

    @Test
    void playerCloseAndQuitAreReportedOnce() {
        GuiFixture.FakePlayer player = fixture.player();
        GuiEventSink sink = GuiFixture.sink();
        backend.open(GuiFixture.view(UUID.randomUUID(), 5L, player, "menu", 9), sink);
        InventoryView view = player.view;

        listener.onClose(new InventoryCloseEvent(view));
        listener.onClose(new InventoryCloseEvent(view));
        GuiPlatformClose close = Fakes.calls(sink, "close").get(0).arg(0);
        assertEquals(Arrays.asList(5L, GuiCloseReason.PLAYER), Arrays.asList(close.revision(), close.reason()));
        assertEquals(1, Fakes.calls(sink, "close").size());
        assertEquals(0, backend.openSessions());

        InventoryClickEvent late = click(view, 1, ClickType.LEFT);
        listener.onClick(late);
        assertTrue(late.isCancelled());
        assertTrue(Fakes.calls(sink, "click").isEmpty());

        GuiFixture.FakePlayer quitting = fixture.player();
        GuiEventSink quitSink = GuiFixture.sink();
        backend.open(GuiFixture.view(UUID.randomUUID(), 1L, quitting, "menu", 9), quitSink);
        backend.open(GuiFixture.view(UUID.randomUUID(), 1L, fixture.player(), "menu", 9), GuiFixture.sink());
        // PlayerQuitEvent needs server internals to construct; the listener only forwards the id.
        backend.playerQuit(quitting.id);
        assertEquals(1, Fakes.calls(quitSink, "close").size());
        assertEquals(1, backend.openSessions());
    }

    @Test
    void sinkFailuresAreReportedAndDoNotEscape() {
        GuiFixture.FakePlayer player = fixture.player();
        GuiEventSink failing = Fakes.of(GuiEventSink.class)
                .on("click", args -> { throw new IllegalStateException("click"); })
                .on("drag", args -> { throw new IllegalStateException("drag"); })
                .on("close", args -> { throw new IllegalStateException("close"); })
                .build();
        backend.open(GuiFixture.view(UUID.randomUUID(), 1L, player, "menu", 9), failing);
        InventoryView view = player.view;
        listener.onClick(click(view, 1, ClickType.LEFT));
        listener.onDrag(drag(view, 1));
        listener.onClose(new InventoryCloseEvent(view));
        assertEquals(Arrays.asList("G-Core GUI click handling failed", "G-Core GUI drag handling failed",
                "G-Core GUI close event failed"), fixture.failures);
    }

    @Test
    void closeAllClosesStillOpenNativeInventories() {
        GuiFixture.FakePlayer viewing = fixture.player();
        GuiFixture.FakePlayer elsewhere = fixture.player();
        backend.open(GuiFixture.view(UUID.randomUUID(), 1L, viewing, "menu", 9), GuiFixture.sink());
        backend.open(GuiFixture.view(UUID.randomUUID(), 1L, elsewhere, "menu", 9), GuiFixture.sink());
        elsewhere.view = null;

        assertEquals(1, backend.closeAll());
        assertEquals(0, backend.openSessions());
        assertEquals(1, Fakes.calls(viewing.player, "closeInventory").size());
    }

    @Test
    void inventoryInputTranslation() {
        assertEquals(GuiClickType.LEFT, InventoryEvents.clickType(ClickType.LEFT));
        assertEquals(GuiClickType.RIGHT, InventoryEvents.clickType(ClickType.RIGHT));
        assertEquals(GuiClickType.SHIFT_RIGHT, InventoryEvents.clickType(ClickType.SHIFT_RIGHT));
        assertEquals(GuiClickType.DOUBLE_CLICK, InventoryEvents.clickType(ClickType.DOUBLE_CLICK));
        assertEquals(GuiClickType.NUMBER_KEY, InventoryEvents.clickType(ClickType.NUMBER_KEY));
        assertEquals(GuiClickType.MIDDLE, InventoryEvents.clickType(ClickType.MIDDLE));
        assertEquals(GuiClickType.DROP, InventoryEvents.clickType(ClickType.DROP));
        assertEquals(GuiClickType.CONTROL_DROP, InventoryEvents.clickType(ClickType.CONTROL_DROP));
        assertEquals(GuiClickType.UNKNOWN, InventoryEvents.clickType(ClickType.CREATIVE));
        assertEquals(GuiClickType.UNKNOWN, InventoryEvents.clickType(null));
        assertFalse(InventoryEvents.inTop(-999, 9));
        assertTrue(InventoryEvents.inTop(8, 9));
        assertFalse(InventoryEvents.inTop(9, 9));
        assertEquals(Collections.singleton(3),
                InventoryEvents.topSlots(Arrays.asList(null, 3, 12), 9));
    }

    @Test
    void itemsRenderNamesLoreModelDataAndHiddenFlags() {
        ItemRenderer renderer = new ItemRenderer(TestText.text(), new PaperText());
        ItemStack stack = renderer.render(ItemModel.of("minecraft:diamond_sword", 5, TestText.message("sword"),
                Collections.singletonList(TestText.message("lore")), true, Integer.valueOf(42)), Locales.server());
        assertEquals(Material.DIAMOND_SWORD, stack.getType());
        assertEquals(1, stack.getAmount());
        ItemMeta meta = GuiFixture.METAS.get(GuiFixture.METAS.size() - 1);
        assertEquals(1, Fakes.calls(meta, "setDisplayNameComponent").size());
        java.util.List<?> lore = Fakes.calls(meta, "setLoreComponents").get(0).arg(0);
        assertEquals(2, lore.size());
        assertEquals(Integer.valueOf(42), Fakes.calls(meta, "setCustomModelData").get(0).arg(0));
        assertSame(Enchantment.DURABILITY, Fakes.calls(meta, "addEnchant").get(0).arg(0));
        java.util.List<Object> flags = new java.util.ArrayList<Object>();
        for (Fakes.Call call : Fakes.calls(meta, "addItemFlags")) {
            flags.addAll(Arrays.asList((Object[]) call.args[0]));
        }
        assertTrue(flags.containsAll(Arrays.asList(ItemFlag.HIDE_ENCHANTS, ItemFlag.HIDE_ATTRIBUTES,
                ItemFlag.HIDE_POTION_EFFECTS)));

        ItemStack plain = renderer.render(ItemModel.of("minecraft:stone", 64, null,
                Collections.emptyList(), false, null), Locales.server());
        assertEquals(64, plain.getAmount());
        ItemMeta plainMeta = GuiFixture.METAS.get(GuiFixture.METAS.size() - 1);
        assertTrue(Fakes.calls(plainMeta, "setDisplayNameComponent").isEmpty());
        assertTrue(Fakes.calls(plainMeta, "addEnchant").isEmpty());
    }

    @Test
    void unknownOrNonItemMaterialsBecomeBarriers() {
        assertEquals(Material.STONE, GuiFixture.material("minecraft:stone"));
        assertEquals(Material.BARRIER, GuiFixture.material("minecraft:air"));
        assertEquals(Material.BARRIER, GuiFixture.material("minecraft:water"));
        assertEquals(Material.BARRIER, GuiFixture.material("minecraft:no_such_item"));
        assertEquals(Material.BARRIER, GuiFixture.material("g-alchemist:stone"));
    }

    private static InventoryClickEvent click(InventoryView view, int rawSlot, ClickType type) {
        return new InventoryClickEvent(view, InventoryType.SlotType.CONTAINER, rawSlot, type,
                InventoryAction.PICKUP_ALL);
    }

    private static InventoryDragEvent drag(InventoryView view, int... rawSlots) {
        Map<Integer, ItemStack> slots = new HashMap<Integer, ItemStack>();
        for (int slot : rawSlots) slots.put(Integer.valueOf(slot), new ItemStack(Material.STONE));
        return new InventoryDragEvent(view, null, new ItemStack(Material.STONE), false, slots);
    }
}
