// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.paper.internal.gui;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.TreeSet;
import org.bukkit.event.inventory.ClickType;
import xyz.gortex.gmcplugins.core.gui.GuiClickType;

/** Pure translation of Bukkit inventory input into the G-Core GUI model. */
public final class InventoryEvents {
    private InventoryEvents() {
        throw new AssertionError("No instances");
    }

    public static GuiClickType clickType(ClickType click) {
        if (click == null) return GuiClickType.UNKNOWN;
        switch (click) {
            case LEFT: return GuiClickType.LEFT;
            case RIGHT: return GuiClickType.RIGHT;
            case SHIFT_LEFT: return GuiClickType.SHIFT_LEFT;
            case SHIFT_RIGHT: return GuiClickType.SHIFT_RIGHT;
            case DOUBLE_CLICK: return GuiClickType.DOUBLE_CLICK;
            case NUMBER_KEY: return GuiClickType.NUMBER_KEY;
            case MIDDLE: return GuiClickType.MIDDLE;
            case DROP: return GuiClickType.DROP;
            case CONTROL_DROP: return GuiClickType.CONTROL_DROP;
            default: return GuiClickType.UNKNOWN;
        }
    }

    /** Whether a raw view slot belongs to the top (G-Core) inventory. */
    public static boolean inTop(int rawSlot, int topSize) {
        return rawSlot >= 0 && rawSlot < topSize;
    }

    /** Top-inventory slots touched by a drag, in ascending order. */
    public static Set<Integer> topSlots(Collection<Integer> rawSlots, int topSize) {
        Set<Integer> sorted = new TreeSet<Integer>();
        for (Integer slot : rawSlots) {
            if (slot != null && inTop(slot.intValue(), topSize)) sorted.add(slot);
        }
        return new LinkedHashSet<Integer>(sorted);
    }
}
