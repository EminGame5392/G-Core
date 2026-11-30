// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.command.internal.argument;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.Arrays;
import java.util.Collections;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import xyz.gortex.gmcplugins.core.command.ArgumentType;
import xyz.gortex.gmcplugins.core.result.GCoreResult;

class ArgumentParserTest {
    private final CommandParser parser = new CommandParser();

    @Test
    void parsesEveryStandardType() {
        assertParsed(StandardArgumentTypes.string(), "hello", "hello");
        assertParsed(StandardArgumentTypes.bool(), "true", Boolean.TRUE);
        assertParsed(StandardArgumentTypes.integer(1, 10), "7", Integer.valueOf(7));
        assertParsed(StandardArgumentTypes.longInteger(1L, 10L), "9", Long.valueOf(9L));
        assertParsed(StandardArgumentTypes.decimal(new BigDecimal("0.1"), new BigDecimal("2.5")),
                "1.25", new BigDecimal("1.25"));
        assertParsed(StandardArgumentTypes.enumeration(Mode.class), "fast", Mode.FAST);
        assertParsed(StandardArgumentTypes.duration(), "15s", Duration.ofSeconds(15));
        UUID uuid = UUID.fromString("00112233-4455-6677-8899-aabbccddeeff");
        assertParsed(StandardArgumentTypes.uuid(), uuid.toString(), uuid);
        assertParsed(StandardArgumentTypes.identifier(), "g-core:command/test", "g-core:command/test");
    }

    @Test
    void greedyStringConsumesRemainingTokens() {
        GCoreResult<ParsedValue<String>> result = parser.parse(
                StandardArgumentTypes.greedyString(), Arrays.asList("hello", "real", "world"), 0);

        assertTrue(result.isSuccess());
        assertEquals("hello real world", result.value().get().value());
        assertEquals(3, result.value().get().consumedTokens());
    }

    @Test
    void malformedValuesReturnExactInvalidUsageCode() {
        assertInvalid(StandardArgumentTypes.bool(), "yes");
        assertInvalid(StandardArgumentTypes.integer(1, 2), "3");
        assertInvalid(StandardArgumentTypes.longInteger(1L, 2L), "x");
        assertInvalid(StandardArgumentTypes.decimal(BigDecimal.ZERO, BigDecimal.ONE), "1.1");
        assertInvalid(StandardArgumentTypes.enumeration(Mode.class), "turbo");
        assertInvalid(StandardArgumentTypes.duration(), "forever");
        assertInvalid(StandardArgumentTypes.uuid(), "uuid");
        assertInvalid(StandardArgumentTypes.identifier(), "Wrong Value");
        assertFalse(parser.parse(StandardArgumentTypes.string(), Collections.<String>emptyList(), 0)
                .isSuccess());
    }

    @Test
    void platformExtensionUsesPublicArgumentBoundary() {
        ArgumentType<String> world = new ArgumentType<String>() {
            @Override public String id() { return "world"; }
            @Override public GCoreResult<String> parse(String input) {
                return GCoreResult.success("world:" + input);
            }
            @Override public java.util.List<String> examples() {
                return Collections.singletonList("spawn");
            }
        };

        GCoreResult<ParsedValue<String>> result =
                parser.parse(world, Collections.singletonList("spawn"), 0);

        assertEquals("world:spawn", result.value().get().value());
        assertEquals(1, result.value().get().consumedTokens());
    }

    @Test
    void brokenPlatformExtensionReturnsInvalidUsage() {
        ArgumentType<String> broken = new ArgumentType<String>() {
            @Override public String id() { return "custom:broken"; }
            @Override public GCoreResult<String> parse(String input) {
                throw new IllegalStateException("broken");
            }
            @Override public java.util.List<String> examples() {
                return Collections.singletonList("value");
            }
        };

        assertInvalid(broken, "value");
    }

    private <T> void assertParsed(ArgumentType<T> type, String input, T expected) {
        GCoreResult<ParsedValue<T>> result =
                parser.parse(type, Collections.singletonList(input), 0);
        assertTrue(result.isSuccess());
        assertEquals(expected, result.value().get().value());
        assertEquals(1, result.value().get().consumedTokens());
    }

    private void assertInvalid(ArgumentType<?> type, String input) {
        GCoreResult<? extends ParsedValue<?>> result =
                parser.parse(type, Collections.singletonList(input), 0);
        assertFalse(result.isSuccess());
        assertEquals("COMMAND_INVALID_USAGE", result.problem().get().code());
    }

    private enum Mode { FAST, SAFE }
}
