// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.gui;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.regex.Pattern;
import xyz.gortex.gmcplugins.core.localization.LocalizedMessage;

/** Platform-neutral item presentation for one GUI slot. */
public final class ItemModel {
    private static final Pattern MATERIAL =
            Pattern.compile("[a-z0-9][a-z0-9._-]{0,63}:[a-z0-9][a-z0-9/._-]{0,127}");

    private final String material;
    private final int amount;
    private final LocalizedMessage displayName;
    private final List<LocalizedMessage> lore;
    private final boolean glint;
    private final Integer customModelData;

    private ItemModel(
            String material,
            int amount,
            LocalizedMessage displayName,
            List<LocalizedMessage> lore,
            boolean glint,
            Integer customModelData) {
        this.material = requireMaterial(material);
        if (amount < 1) throw new IllegalArgumentException("amount must be positive");
        if (customModelData != null && customModelData.intValue() < 0) {
            throw new IllegalArgumentException("customModelData must not be negative");
        }
        this.amount = amount;
        this.displayName = displayName;
        ArrayList<LocalizedMessage> copy = new ArrayList<LocalizedMessage>(
                Objects.requireNonNull(lore, "lore"));
        for (LocalizedMessage line : copy) Objects.requireNonNull(line, "lore line");
        this.lore = Collections.unmodifiableList(copy);
        this.glint = glint;
        this.customModelData = customModelData;
    }

    public static ItemModel of(
            String material,
            int amount,
            LocalizedMessage displayName,
            List<LocalizedMessage> lore,
            boolean glint,
            Integer customModelData) {
        return new ItemModel(material, amount, displayName, lore, glint, customModelData);
    }

    public String material() { return material; }
    public int amount() { return amount; }
    public Optional<LocalizedMessage> displayName() { return Optional.ofNullable(displayName); }
    public List<LocalizedMessage> lore() { return lore; }
    public boolean glint() { return glint; }
    public OptionalInt customModelData() {
        return customModelData == null
                ? OptionalInt.empty()
                : OptionalInt.of(customModelData.intValue());
    }

    private static String requireMaterial(String value) {
        String checked = Objects.requireNonNull(value, "material");
        if (!MATERIAL.matcher(checked).matches()) {
            throw new IllegalArgumentException("material must be a namespaced identifier");
        }
        return checked;
    }
}
