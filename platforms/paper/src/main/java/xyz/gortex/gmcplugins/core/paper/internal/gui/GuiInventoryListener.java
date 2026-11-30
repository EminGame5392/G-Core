// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.paper.internal.gui;

import java.util.Objects;
import java.util.Set;
import java.util.function.BiConsumer;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import xyz.gortex.gmcplugins.core.gui.spi.GuiPlatformClick;
import xyz.gortex.gmcplugins.core.gui.spi.GuiPlatformDrag;

/**
 * While a G-Core inventory is the top inventory, every click and drag is cancelled:
 * top and bottom inventory, shift-click, double-click collect, number keys and drops.
 * Only top-inventory input reaches the runtime. The cancel is repeated at HIGHEST so a
 * later plugin cannot re-enable the native transfer.
 */
public final class GuiInventoryListener implements Listener {
    private final PaperGuiBackend backend;
    private final BiConsumer<String, Throwable> failures;

    public GuiInventoryListener(PaperGuiBackend backend, BiConsumer<String, Throwable> failures) {
        this.backend = Objects.requireNonNull(backend, "backend");
        this.failures = Objects.requireNonNull(failures, "failures");
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onClick(InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();
        GuiInventoryHolder holder = backend.holder(top);
        if (holder == null) return;
        deny(event);
        if (holder.finished() || !InventoryEvents.inTop(event.getRawSlot(), top.getSize())) return;
        try {
            holder.sink().click(GuiPlatformClick.cancelled(holder.revision(), event.getRawSlot(),
                    InventoryEvents.clickType(event.getClick())));
        } catch (RuntimeException failure) {
            failures.accept("G-Core GUI click handling failed", failure);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void keepClickCancelled(InventoryClickEvent event) {
        if (backend.holder(event.getView().getTopInventory()) != null) deny(event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDrag(InventoryDragEvent event) {
        Inventory top = event.getView().getTopInventory();
        GuiInventoryHolder holder = backend.holder(top);
        if (holder == null) return;
        event.setCancelled(true);
        event.setResult(Event.Result.DENY);
        Set<Integer> slots = InventoryEvents.topSlots(event.getRawSlots(), top.getSize());
        if (holder.finished() || slots.isEmpty()) return;
        try {
            holder.sink().drag(GuiPlatformDrag.cancelled(holder.revision(), slots));
        } catch (RuntimeException failure) {
            failures.accept("G-Core GUI drag handling failed", failure);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void keepDragCancelled(InventoryDragEvent event) {
        if (backend.holder(event.getView().getTopInventory()) != null) {
            event.setCancelled(true);
            event.setResult(Event.Result.DENY);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onClose(InventoryCloseEvent event) {
        GuiInventoryHolder holder = backend.holder(event.getInventory());
        if (holder != null) backend.playerClosed(holder);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        backend.playerQuit(event.getPlayer().getUniqueId());
    }

    private static void deny(InventoryClickEvent event) {
        event.setCancelled(true);
        event.setResult(Event.Result.DENY);
    }
}
