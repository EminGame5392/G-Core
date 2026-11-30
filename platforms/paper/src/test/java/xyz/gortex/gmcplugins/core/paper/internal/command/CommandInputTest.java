// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.paper.internal.command;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.Arrays;
import java.util.Collections;
import java.util.Locale;
import java.util.UUID;
import org.bukkit.command.BlockCommandSender;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.command.RemoteConsoleCommandSender;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;
import xyz.gortex.gmcplugins.core.command.CommandSubject;
import xyz.gortex.gmcplugins.core.command.CommandSubjectType;
import xyz.gortex.gmcplugins.core.localization.LocaleContext;
import xyz.gortex.gmcplugins.core.paper.internal.Fakes;
import xyz.gortex.gmcplugins.core.paper.internal.text.Locales;

class CommandInputTest {
    @Test
    void executionTokensDropBlanksFromRepeatedSpaces() {
        assertEquals(Arrays.asList("mix", "fire"),
                CommandInput.executionTokens(new String[] {"", "mix", "", "fire", null}));
        assertEquals(Collections.emptyList(), CommandInput.executionTokens(new String[0]));
    }

    @Test
    void suggestionTokensKeepTheTokenBeingTyped() {
        assertEquals(Collections.singletonList(""), CommandInput.suggestionTokens(new String[0]));
        assertEquals(Arrays.asList("mix", ""), CommandInput.suggestionTokens(new String[] {"mix", "", ""}));
        assertEquals(Arrays.asList("mix", "fi"), CommandInput.suggestionTokens(new String[] {"mix", "fi"}));
        assertEquals(Collections.singletonList(""), CommandInput.suggestionTokens(new String[] {null}));
    }

    @Test
    void parseBufferKeepsNamespaceAndArguments() {
        CommandInput.Buffer plain = CommandInput.parseBuffer("/Alchemy mix sp");
        assertEquals("alchemy", plain.label());
        assertArrayEquals(new String[] {"mix", "sp"}, plain.args());

        CommandInput.Buffer namespaced = CommandInput.parseBuffer("g-alchemist:alchemy ");
        assertEquals("g-alchemist:alchemy", namespaced.label());
        assertArrayEquals(new String[] {""}, namespaced.args());
    }

    @Test
    void parseBufferIgnoresIncompleteLabels() {
        assertNull(CommandInput.parseBuffer(null));
        assertNull(CommandInput.parseBuffer("/alch"));
        assertNull(CommandInput.parseBuffer("/ mix"));
    }

    @Test
    void sendersMapToSubjectsAndLocales() {
        UUID id = UUID.randomUUID();
        Player player = Fakes.of(Player.class).returning("getName", "Steve")
                .returning("getUniqueId", id).returning("getLocale", "en_us").build();
        CommandSubject subject = Senders.subject(player);
        assertEquals(CommandSubjectType.PLAYER, subject.type());
        assertEquals(id, subject.uniqueId().get());
        LocaleContext locale = Senders.locale(player);
        assertEquals(new Locale("en", "US"), locale.clientLocale().get());
        assertEquals(Locales.SERVER, locale.serverLocale());

        assertEquals(CommandSubjectType.CONSOLE, Senders.subject(named(ConsoleCommandSender.class)).type());
        assertEquals(CommandSubjectType.REMOTE_CONSOLE,
                Senders.subject(named(RemoteConsoleCommandSender.class)).type());
        assertEquals(CommandSubjectType.COMMAND_BLOCK, Senders.subject(named(BlockCommandSender.class)).type());
        CommandSubject other = Senders.subject(Fakes.of(CommandSender.class).build());
        assertEquals(CommandSubjectType.OTHER, other.type());
        assertEquals("unknown", other.name());
        assertEquals(false, Senders.locale(named(ConsoleCommandSender.class)).clientLocale().isPresent());
    }

    private static <T extends CommandSender> T named(Class<T> type) {
        return Fakes.of(type).returning("getName", "CONSOLE").build();
    }
}
