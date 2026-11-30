// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.config;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class UnknownKeyPolicyTest {
    @Test
    void objectSchemaHonorsEveryUnknownKeyPolicy() {
        Map<String, ConfigNode> values = new LinkedHashMap<String, ConfigNode>();
        values.put("value", ConfigNodes.scalar("ready"));
        values.put("extra", ConfigNodes.scalar("ignored"));
        ConfigNode node = ConfigNodes.mapping(values);

        ConfigurationSchema<Box> rejecting = schema(UnknownKeyPolicy.REJECT);
        ConfigurationSchema<Box> warning = schema(UnknownKeyPolicy.WARN);
        ConfigurationSchema<Box> ignoring = schema(UnknownKeyPolicy.IGNORE);

        assertFalse(rejecting.validateNode(node).isValid());
        assertFalse(rejecting.decode(node).isSuccess());
        assertTrue(warning.validateNode(node).isValid());
        assertFalse(warning.validateNode(node).warnings().isEmpty());
        assertTrue(warning.decode(node).isSuccess());
        assertTrue(ignoring.validateNode(node).isValid());
        assertTrue(ignoring.validateNode(node).warnings().isEmpty());
    }

    private static ConfigurationSchema<Box> schema(UnknownKeyPolicy policy) {
        return Schemas.object(Box::new)
                .unknownKeys(policy)
                .required("value", Schemas.string(), Box::value)
                .build(value -> value);
    }

    static final class Box {
        private String value;

        void value(String value) {
            this.value = value;
        }
    }
}
