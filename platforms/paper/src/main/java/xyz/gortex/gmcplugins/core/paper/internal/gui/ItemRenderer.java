// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.paper.internal.gui;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import net.kyori.adventure.text.Component;
import net.md_5.bungee.api.chat.BaseComponent;
import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import xyz.gortex.gmcplugins.core.gui.ItemModel;
import xyz.gortex.gmcplugins.core.localization.LocaleContext;
import xyz.gortex.gmcplugins.core.localization.LocalizedMessage;
import xyz.gortex.gmcplugins.core.paper.internal.text.PaperText;
import xyz.gortex.gmcplugins.core.text.TextLocalizationService;

/** Builds display-only item stacks from immutable item models. Server thread only. */
public final class ItemRenderer {
    private final TextLocalizationService text;
    private final PaperText paperText;

    public ItemRenderer(TextLocalizationService text, PaperText paperText) {
        this.text = Objects.requireNonNull(text, "text");
        this.paperText = Objects.requireNonNull(paperText, "paperText");
    }

    public ItemStack render(ItemModel model, LocaleContext locale) {
        Material material = material(model.material());
        ItemStack stack = new ItemStack(material, Math.min(model.amount(), material.getMaxStackSize()));
        ItemMeta meta = stack.getItemMeta();
        if (meta == null) return stack;
        if (model.displayName().isPresent()) {
            meta.setDisplayNameComponent(paperText.item(text.render(model.displayName().get(), locale)));
        }
        if (!model.lore().isEmpty()) {
            List<BaseComponent[]> lore = new ArrayList<BaseComponent[]>();
            for (LocalizedMessage line : model.lore()) {
                for (Component part : text.renderLines(line, locale)) lore.add(paperText.item(part));
            }
            meta.setLoreComponents(lore);
        }
        if (model.customModelData().isPresent()) {
            meta.setCustomModelData(Integer.valueOf(model.customModelData().getAsInt()));
        }
        if (model.glint()) {
            meta.addEnchant(Enchantment.DURABILITY, 1, true);
            meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
        }
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_POTION_EFFECTS);
        stack.setItemMeta(meta);
        return stack;
    }

    /** Resolves a namespaced id; unknown or non-item materials become a barrier. */
    static Material material(String namespacedId) {
        Material material = namespacedId.startsWith("minecraft:")
                ? Material.matchMaterial(namespacedId.substring("minecraft:".length()))
                : null;
        return material == null || !material.isItem() || material.isAir() ? Material.BARRIER : material;
    }
}
