// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import xyz.gortex.gmcplugins.core.result.GCoreResult;

class PrimitiveSchemaTest {
    @Test
    void primitiveSchemasDecodeApprovedScalarKinds() {
        assertEquals("hello", Schemas.string().decode(ConfigNodes.scalar("hello")).value().get());
        assertTrue(Schemas.bool().decode(ConfigNodes.scalar("true")).value().get());
        assertEquals(
                Integer.valueOf(8),
                Schemas.integer(1, 32).decode(ConfigNodes.scalar("8")).value().get());
        assertEquals(
                new BigDecimal("1.25"),
                Schemas.decimal(new BigDecimal("0"), new BigDecimal("2"))
                        .decode(ConfigNodes.scalar("1.25")).value().get());
        assertEquals(
                Duration.ofSeconds(2),
                Schemas.duration().decode(ConfigNodes.scalar("2s")).value().get());

        Map<String, Mode> modes = new LinkedHashMap<String, Mode>();
        modes.put("safe", Mode.SAFE);
        modes.put("fast", Mode.FAST);
        assertEquals(
                Mode.FAST,
                Schemas.enumeration(modes).decode(ConfigNodes.scalar("fast")).value().get());
    }

    @Test
    void primitiveSchemasRejectInvalidOrOutOfRangeValues() {
        assertFalse(Schemas.bool().decode(ConfigNodes.scalar("yes")).isSuccess());
        assertFalse(Schemas.integer(1, 10).decode(ConfigNodes.scalar("11")).isSuccess());
        assertFalse(Schemas.integer(1, 10).decode(ConfigNodes.scalar("999999999999")).isSuccess());
        assertFalse(Schemas.duration().decode(ConfigNodes.scalar("forever")).isSuccess());
        assertFalse(Schemas.string().decode(ConfigNodes.sequence(
                java.util.Collections.<ConfigNode>emptyList())).isSuccess());
    }

    @Test
    void explicitCustomCodecParticipatesWithoutReflection() {
        ConfigCodec<Long> hexadecimal = new ConfigCodec<Long>() {
            @Override
            public GCoreResult<Long> decode(ConfigNode node) {
                try {
                    return GCoreResult.success(Long.valueOf(node.scalar().get(), 16));
                } catch (RuntimeException error) {
                    return GCoreResult.failure(
                            xyz.gortex.gmcplugins.core.result.GCoreProblem.of(
                                    "HEX_INVALID", "gcore.error.hex"));
                }
            }

            @Override
            public ConfigNode encode(Long value) {
                return ConfigNodes.scalar(Long.toHexString(value.longValue()));
            }
        };
        ConfigurationSchema<Long> schema = Schemas.custom(
                hexadecimal, value -> ConfigValidation.valid());

        assertEquals(Long.valueOf(255L), schema.decode(ConfigNodes.scalar("ff")).value().get());
        assertEquals("ff", schema.encode(Long.valueOf(255L)).scalar().get());
    }

    private enum Mode {
        SAFE,
        FAST
    }
}
