// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ObjectSchemaTest {
    @Test
    void objectSchemaBuildsImmutableDomainValue() {
        ConfigurationSchema<PoolConfig> schema = Schemas.object(PoolConfig.Builder::new)
                .required("size", Schemas.integer(1, 32), PoolConfig.Builder::size)
                .optional(
                        "timeout",
                        Schemas.duration(),
                        Duration.ofSeconds(5),
                        PoolConfig.Builder::timeout)
                .build(PoolConfig.Builder::build);
        Map<String, ConfigNode> values = new LinkedHashMap<String, ConfigNode>();
        values.put("size", ConfigNodes.scalar("8"));
        values.put("timeout", ConfigNodes.scalar("2s"));

        PoolConfig decoded = schema.decode(ConfigNodes.mapping(values)).value().get();

        assertEquals(8, decoded.size());
        assertEquals(Duration.ofSeconds(2), decoded.timeout());
    }

    @Test
    void objectSchemaAppliesDefaultsAndCrossFieldValidation() {
        ConfigurationSchema<PoolConfig> base = Schemas.object(PoolConfig.Builder::new)
                .required("size", Schemas.integer(1, 32), PoolConfig.Builder::size)
                .optional(
                        "timeout",
                        Schemas.duration(),
                        Duration.ofSeconds(5),
                        PoolConfig.Builder::timeout)
                .build(PoolConfig.Builder::build);
        ConfigurationSchema<PoolConfig> schema = Schemas.validated(base, value ->
                value.size() > 16
                        ? ConfigValidation.invalid(java.util.Collections.singletonList(
                                xyz.gortex.gmcplugins.core.result.GCoreProblem.of(
                                        "POOL_TOO_LARGE", "gcore.error.pool-too-large")))
                        : ConfigValidation.valid());
        Map<String, ConfigNode> values = new LinkedHashMap<String, ConfigNode>();
        values.put("size", ConfigNodes.scalar("8"));
        PoolConfig decoded = schema.decode(ConfigNodes.mapping(values)).value().get();
        assertEquals(Duration.ofSeconds(5), decoded.timeout());

        values.put("size", ConfigNodes.scalar("24"));
        assertFalse(schema.decode(ConfigNodes.mapping(values)).isSuccess());
    }

    static final class PoolConfig {
        private final int size;
        private final Duration timeout;

        PoolConfig(int size, Duration timeout) {
            this.size = size;
            this.timeout = timeout;
        }

        int size() {
            return size;
        }

        Duration timeout() {
            return timeout;
        }

        static final class Builder {
            private int size;
            private Duration timeout;

            void size(Integer value) {
                size = value.intValue();
            }

            void timeout(Duration value) {
                timeout = value;
            }

            PoolConfig build() {
                return new PoolConfig(size, timeout);
            }
        }
    }
}
