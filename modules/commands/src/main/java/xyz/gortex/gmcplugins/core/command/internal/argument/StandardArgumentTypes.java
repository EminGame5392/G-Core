// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.command.internal.argument;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import xyz.gortex.gmcplugins.core.command.ArgumentType;
import xyz.gortex.gmcplugins.core.result.GCoreResult;

/** Built-in platform-neutral command argument types. */
public final class StandardArgumentTypes {
    interface Greedy { }

    private StandardArgumentTypes() {
        throw new AssertionError("No instances");
    }

    public static ArgumentType<String> string() {
        return type("string", value -> value, "text");
    }

    public static ArgumentType<String> greedyString() {
        return new GreedyStringType();
    }

    public static ArgumentType<Boolean> bool() {
        return type("boolean", value -> {
            if ("true".equalsIgnoreCase(value)) return Boolean.TRUE;
            if ("false".equalsIgnoreCase(value)) return Boolean.FALSE;
            throw new IllegalArgumentException("not a boolean");
        }, "true", "false");
    }

    public static ArgumentType<Integer> integer(int minimum, int maximum) {
        requireRange(minimum <= maximum);
        return type("integer", value -> {
            int parsed = Integer.parseInt(value);
            if (parsed < minimum || parsed > maximum) throw new IllegalArgumentException("out of range");
            return parsed;
        }, String.valueOf(minimum));
    }

    public static ArgumentType<Long> longInteger(long minimum, long maximum) {
        requireRange(minimum <= maximum);
        return type("long", value -> {
            long parsed = Long.parseLong(value);
            if (parsed < minimum || parsed > maximum) throw new IllegalArgumentException("out of range");
            return parsed;
        }, String.valueOf(minimum));
    }

    public static ArgumentType<BigDecimal> decimal(BigDecimal minimum, BigDecimal maximum) {
        Objects.requireNonNull(minimum, "minimum");
        Objects.requireNonNull(maximum, "maximum");
        requireRange(minimum.compareTo(maximum) <= 0);
        return type("decimal", value -> {
            BigDecimal parsed = new BigDecimal(value);
            if (parsed.compareTo(minimum) < 0 || parsed.compareTo(maximum) > 0) {
                throw new IllegalArgumentException("out of range");
            }
            return parsed;
        }, minimum.toPlainString());
    }

    public static <E extends Enum<E>> ArgumentType<E> enumeration(Class<E> enumType) {
        E[] constants = Objects.requireNonNull(enumType, "enumType").getEnumConstants();
        if (constants.length == 0) throw new IllegalArgumentException("enum has no constants");
        return type("enum", value -> Enum.valueOf(enumType, value.toUpperCase(Locale.ROOT)),
                constants[0].name().toLowerCase(Locale.ROOT));
    }

    public static ArgumentType<Duration> duration() {
        return type("duration", StandardArgumentTypes::parseDuration, "15s");
    }

    public static ArgumentType<UUID> uuid() {
        return type("uuid", UUID::fromString, "00112233-4455-6677-8899-aabbccddeeff");
    }

    public static ArgumentType<String> identifier() {
        return type("identifier", value -> {
            if (!value.matches("[a-z0-9][a-z0-9._-]{0,63}:[a-z0-9][a-z0-9._/-]{0,127}")) {
                throw new IllegalArgumentException("not a namespaced identifier");
            }
            return value;
        }, "g-core:value");
    }

    private static Duration parseDuration(String value) {
        if (!value.matches("[1-9][0-9]*(ms|s|m|h|d)")) {
            throw new IllegalArgumentException("not a duration");
        }
        long amount = Long.parseLong(value.replaceAll("[a-z]+$", ""));
        String unit = value.replaceAll("^[0-9]+", "");
        if ("ms".equals(unit)) return Duration.ofMillis(amount);
        if ("s".equals(unit)) return Duration.ofSeconds(amount);
        if ("m".equals(unit)) return Duration.ofMinutes(amount);
        if ("h".equals(unit)) return Duration.ofHours(amount);
        return Duration.ofDays(amount);
    }

    private static void requireRange(boolean valid) {
        if (!valid) throw new IllegalArgumentException("minimum exceeds maximum");
    }

    private static <T> ArgumentType<T> type(
            String id, Function<String, T> parser, String... examples) {
        return new Base<T>(id, Arrays.asList(examples)) {
            @Override
            public GCoreResult<T> parse(String input) {
                try {
                    return GCoreResult.success(parser.apply(input));
                } catch (RuntimeException error) {
                    return CommandParser.invalid();
                }
            }
        };
    }

    private abstract static class Base<T> implements ArgumentType<T> {
        private final String id;
        private final List<String> examples;

        private Base(String id, List<String> examples) {
            this.id = id;
            this.examples = Collections.unmodifiableList(examples);
        }

        @Override public String id() { return id; }
        @Override public List<String> examples() { return examples; }
    }

    private static final class GreedyStringType extends Base<String> implements Greedy {
        private GreedyStringType() {
            super("greedy-string", Collections.singletonList("some text"));
        }

        @Override
        public GCoreResult<String> parse(String input) {
            return input.isEmpty() ? CommandParser.invalid() : GCoreResult.success(input);
        }
    }
}
