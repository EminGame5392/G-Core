// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.paper.internal.text;

import java.util.Objects;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import net.kyori.adventure.text.serializer.json.JSONOptions;
import net.md_5.bungee.api.chat.BaseComponent;
import net.md_5.bungee.api.chat.TextComponent;
import net.md_5.bungee.chat.ComponentSerializer;

/**
 * Bridges G-Core Adventure components to Paper 1.16.5 without sharing Adventure types.
 * Inside the legacy JAR Adventure is relocated, so text crosses the boundary as JSON in
 * the 1.16.5 format and is read back by the server's BungeeCord Chat API.
 */
public final class PaperText {
    /** Minecraft 1.16.5 data version; selects the JSON shape the server understands. */
    public static final int DATA_VERSION_1_16_5 = 2586;

    private final GsonComponentSerializer serializer = GsonComponentSerializer.builder()
            .options(JSONOptions.byDataVersion().at(DATA_VERSION_1_16_5))
            .build();

    public String json(Component component) {
        return serializer.serialize(Objects.requireNonNull(component, "component"));
    }

    /** Chat components for {@code Player.spigot().sendMessage}. */
    public BaseComponent[] chat(Component component) {
        return ComponentSerializer.parse(json(component));
    }

    /** Item name or lore line; vanilla italics are switched off unless the template sets them. */
    public BaseComponent[] item(Component component) {
        return chat(Component.text()
                .decoration(TextDecoration.ITALIC, false)
                .append(Objects.requireNonNull(component, "component"))
                .build());
    }

    /** Section-sign text for APIs that only accept strings, such as inventory titles. */
    public String legacy(Component component) {
        return TextComponent.toLegacyText(chat(component));
    }
}
