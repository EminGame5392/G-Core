// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.paper.internal.text;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.md_5.bungee.api.chat.BaseComponent;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.entity.Player;
import org.bukkit.entity.Player.Spigot;
import org.junit.jupiter.api.Test;
import xyz.gortex.gmcplugins.core.command.CommandResult;
import xyz.gortex.gmcplugins.core.paper.internal.Fakes;
import xyz.gortex.gmcplugins.core.paper.internal.TestText;
import xyz.gortex.gmcplugins.core.result.GCoreProblem;

class PaperTextTest {
    private final PaperText text = new PaperText();

    @Test
    void chatKeepsColorsDecorationsAndHexForOneSixteen() {
        Component component = Component.text("Зелье ", NamedTextColor.GREEN)
                .append(Component.text("огня", TextColor.color(0xFF8800)).decorate(TextDecoration.BOLD));
        BaseComponent[] chat = text.chat(component);
        assertEquals("Зелье огня", TextComponent.toPlainText(chat));
        assertTrue(text.json(component).contains("\"color\":\"#FF8800\""));
        assertEquals("§aЗелье §x§F§F§8§8§0§0§lогня", text.legacy(component));
    }

    @Test
    void itemTextDisablesVanillaItalics() {
        BaseComponent[] item = text.item(Component.text("Меч"));
        assertFalse(item[0].isItalic());
        assertEquals("Меч", TextComponent.toPlainText(item));
        BaseComponent[] italic = text.item(Component.text("Меч").decorate(TextDecoration.ITALIC));
        assertTrue(italic[0].getExtra().get(0).isItalic());
    }

    @Test
    void clientLocalesAreParsedLeniently() {
        assertEquals(new Locale("ru", "RU"), Locales.parseClient("ru_ru"));
        assertEquals(new Locale("en", "US"), Locales.parseClient(" en-US "));
        assertEquals(new Locale("lol", ""), Locales.parseClient("lol"));
        assertNull(Locales.parseClient(null));
        assertNull(Locales.parseClient("ru_ru_x"));
        assertFalse(Locales.forClient("???").clientLocale().isPresent());
        assertEquals(Locales.SERVER, Locales.server().serverLocale());
    }

    @Test
    void messengerUsesComponentsForPlayersAndPlainTextOtherwise() {
        List<BaseComponent[]> chat = new ArrayList<BaseComponent[]>();
        Spigot spigot = new Spigot() {
            @Override public void sendMessage(BaseComponent... components) { chat.add(components); }
        };
        Player player = Fakes.of(Player.class).returning("spigot", spigot).returning("getLocale", "ru_ru").build();
        PaperMessenger messenger = TestText.messenger();
        messenger.sendResult(player, CommandResult.success(TestText.message("done")));
        assertEquals("done", TextComponent.toPlainText(chat.get(0)));

        List<String> plain = new ArrayList<String>();
        ConsoleCommandSender console = Fakes.of(ConsoleCommandSender.class).on("sendMessage", args -> {
            plain.add((String) args[0]);
            return null;
        }).build();
        messenger.sendResult(console, CommandResult.failure(
                GCoreProblem.of("COMMAND_UNAVAILABLE", "gcore.error.command.unavailable")));
        messenger.sendResult(console, CommandResult.success(null));
        assertEquals(java.util.Collections.singletonList("gcore.error.command.unavailable"), plain);
    }

    @Test
    void invalidProblemKeysFallBackToUnknown() {
        assertEquals("gcore.error.unknown", PaperMessenger.problemMessage(
                GCoreProblem.of("SOME_CODE", "Not A Key")).key().value());
        assertEquals(PaperMessenger.NAMESPACE, PaperMessenger.problemMessage(
                GCoreProblem.of("SOME_CODE", "gcore.error.command.internal-error")).key().namespace());
    }
}
