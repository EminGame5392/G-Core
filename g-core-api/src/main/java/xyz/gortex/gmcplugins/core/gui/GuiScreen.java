// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.gui;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;
import xyz.gortex.gmcplugins.core.localization.LocalizedMessage;

/** Immutable inventory screen definition. */
public final class GuiScreen {
    private static final Pattern ID = Pattern.compile("[a-z0-9][a-z0-9._-]{0,63}");

    private final String id;
    private final int size;
    private final LocalizedMessage title;
    private final Map<Integer, GuiElement> elements;
    private final GuiDragHandler dragHandler;
    private final GuiCloseHandler closeHandler;

    private GuiScreen(
            String id,
            int size,
            LocalizedMessage title,
            Map<Integer, GuiElement> elements,
            GuiDragHandler dragHandler,
            GuiCloseHandler closeHandler) {
        this.id = requireId(id);
        if (size < 9 || size > 54 || size % 9 != 0) {
            throw new IllegalArgumentException("size must be a multiple of 9 between 9 and 54");
        }
        this.size = size;
        this.title = Objects.requireNonNull(title, "title");
        LinkedHashMap<Integer, GuiElement> copy = new LinkedHashMap<Integer, GuiElement>(
                Objects.requireNonNull(elements, "elements"));
        for (Map.Entry<Integer, GuiElement> entry : copy.entrySet()) {
            Integer slot = Objects.requireNonNull(entry.getKey(), "slot");
            if (slot.intValue() < 0 || slot.intValue() >= size) {
                throw new IllegalArgumentException("slot is outside screen");
            }
            Objects.requireNonNull(entry.getValue(), "element");
        }
        this.elements = Collections.unmodifiableMap(copy);
        this.dragHandler = dragHandler;
        this.closeHandler = closeHandler;
    }

    public static GuiScreen of(
            String id,
            int size,
            LocalizedMessage title,
            Map<Integer, GuiElement> elements,
            GuiDragHandler dragHandler,
            GuiCloseHandler closeHandler) {
        return new GuiScreen(id, size, title, elements, dragHandler, closeHandler);
    }

    public String id() { return id; }
    public int size() { return size; }
    public LocalizedMessage title() { return title; }
    public Map<Integer, GuiElement> elements() { return elements; }
    public Optional<GuiDragHandler> dragHandler() { return Optional.ofNullable(dragHandler); }
    public Optional<GuiCloseHandler> closeHandler() { return Optional.ofNullable(closeHandler); }

    private static String requireId(String value) {
        String checked = Objects.requireNonNull(value, "id");
        if (!ID.matcher(checked).matches()) throw new IllegalArgumentException("id is invalid");
        return checked;
    }
}
