// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.gui;

import java.util.Objects;
import java.util.Optional;

/** Item and optional click action bound to one slot. */
public final class GuiElement {
    private final ItemModel item;
    private final GuiAction action;

    private GuiElement(ItemModel item, GuiAction action) {
        this.item = Objects.requireNonNull(item, "item");
        this.action = action;
    }

    public static GuiElement of(ItemModel item, GuiAction action) {
        return new GuiElement(item, action);
    }

    public ItemModel item() { return item; }
    public Optional<GuiAction> action() { return Optional.ofNullable(action); }
}
