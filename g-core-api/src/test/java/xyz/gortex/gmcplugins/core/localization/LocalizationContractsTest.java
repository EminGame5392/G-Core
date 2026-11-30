// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.localization;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Test;

class LocalizationContractsTest {
    @Test
    void messageKeyHasValueSemantics() {
        MessageKey first = MessageKey.of("g-rtp", "command.cooldown");
        MessageKey same = MessageKey.of("g-rtp", "command.cooldown");

        assertEquals("g-rtp", first.namespace());
        assertEquals("command.cooldown", first.value());
        assertEquals("g-rtp:command.cooldown", first.toString());
        assertEquals(first, same);
        assertEquals(first.hashCode(), same.hashCode());
        assertNotEquals(first, MessageKey.of("g-rtp", "command.ready"));
        assertNotEquals(first, "g-rtp:command.cooldown");
        assertEquals(first, first);
        assertThrows(IllegalArgumentException.class, () -> MessageKey.of("G-RTP", "ready"));
    }

    @Test
    void typedArgumentsAreCopiedIntoAnImmutableMap() {
        MessageArgument text = MessageArgument.plainText("<red>raw");
        Map<String, MessageArgument> values = new LinkedHashMap<String, MessageArgument>();
        values.put("text", text);
        values.put("count", MessageArgument.number(new BigDecimal("12.5")));
        values.put("enabled", MessageArgument.bool(true));
        values.put("delay", MessageArgument.duration(Duration.ofSeconds(5)));
        values.put("world", MessageArgument.identifier("minecraft:overworld"));

        MessageArguments arguments = MessageArguments.of(values);
        values.clear();

        assertSame(text, arguments.get("text").get());
        assertEquals(MessageArgument.Type.PLAIN_TEXT, text.type());
        assertEquals("<red>raw", text.value());
        assertEquals(MessageArgument.Type.NUMBER, arguments.get("count").get().type());
        assertEquals(MessageArgument.Type.BOOLEAN, arguments.get("enabled").get().type());
        assertEquals(MessageArgument.Type.DURATION, arguments.get("delay").get().type());
        assertEquals(MessageArgument.Type.IDENTIFIER, arguments.get("world").get().type());
        assertFalse(MessageArguments.empty().get("missing").isPresent());
        assertThrows(UnsupportedOperationException.class, () -> arguments.asMap().clear());
        assertThrows(
                IllegalArgumentException.class,
                () -> MessageArgument.identifier("Not Valid"));
    }

    @Test
    void messagesAndLocaleContextPreserveExplicitChoices() {
        MessageKey key = MessageKey.of("g-core", "error.generic");
        MessageArguments arguments = MessageArguments.empty();
        LocalizedMessage message = LocalizedMessage.of(key, arguments);
        LocaleContext context = LocaleContext.of(
                new Locale("uk", "UA"),
                new Locale("en", "US"),
                new Locale("ru", "RU"),
                false);

        assertSame(key, message.key());
        assertSame(arguments, message.arguments());
        assertEquals(new Locale("uk", "UA"), context.explicitLocale().get());
        assertEquals(new Locale("en", "US"), context.clientLocale().get());
        assertEquals(new Locale("ru", "RU"), context.serverLocale());
        assertFalse(context.forceServerLocale());

        LocaleContext forced = LocaleContext.of(null, null, Locale.ROOT, true);
        assertFalse(forced.explicitLocale().isPresent());
        assertFalse(forced.clientLocale().isPresent());
        assertTrue(forced.forceServerLocale());
    }
}
