// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.paper.internal.gui;

import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import xyz.gortex.gmcplugins.core.gui.spi.GuiEventSink;

/**
 * Identity of a G-Core inventory. Menus are recognised by this holder only, never by
 * title. Each native inventory has its own holder; a replaced inventory is marked
 * superseded so its close event is not reported as a player close.
 */
public final class GuiInventoryHolder implements InventoryHolder {
    private final UUID sessionId;
    private final UUID playerId;
    private final GuiEventSink sink;
    private final AtomicBoolean finished = new AtomicBoolean();
    private volatile long revision;
    private volatile boolean superseded;
    private Inventory inventory;
    private String title;
    private int size;

    GuiInventoryHolder(UUID sessionId, UUID playerId, GuiEventSink sink, long revision) {
        this.sessionId = Objects.requireNonNull(sessionId, "sessionId");
        this.playerId = Objects.requireNonNull(playerId, "playerId");
        this.sink = Objects.requireNonNull(sink, "sink");
        this.revision = revision;
    }

    void attach(Inventory value, String renderedTitle, int slots) {
        inventory = Objects.requireNonNull(value, "inventory");
        title = renderedTitle;
        size = slots;
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }

    UUID sessionId() { return sessionId; }

    UUID playerId() { return playerId; }

    GuiEventSink sink() { return sink; }

    long revision() { return revision; }

    void revision(long value) { revision = value; }

    String title() { return title; }

    int size() { return size; }

    boolean superseded() { return superseded; }

    void supersede() { superseded = true; }

    boolean finished() { return finished.get(); }

    /** Marks the holder finished; {@code true} only for the first caller. */
    boolean finish() { return finished.compareAndSet(false, true); }
}
