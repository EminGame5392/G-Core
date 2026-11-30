// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.config;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/** Factories for immutable safe configuration nodes. */
public final class ConfigNodes {
    private static final ConfigNode NULL = new ImmutableNode(
            ConfigNodeType.NULL,
            null,
            Collections.<ConfigNode>emptyList(),
            Collections.<String, ConfigNode>emptyMap());

    private ConfigNodes() {
        throw new AssertionError("No instances");
    }

    public static ConfigNode nullNode() {
        return NULL;
    }

    public static ConfigNode scalar(String value) {
        return new ImmutableNode(
                ConfigNodeType.SCALAR,
                Objects.requireNonNull(value, "value"),
                Collections.<ConfigNode>emptyList(),
                Collections.<String, ConfigNode>emptyMap());
    }

    public static ConfigNode sequence(List<? extends ConfigNode> values) {
        List<ConfigNode> copy = new ArrayList<ConfigNode>(
                Objects.requireNonNull(values, "values"));
        for (ConfigNode value : copy) {
            Objects.requireNonNull(value, "value");
        }
        return new ImmutableNode(
                ConfigNodeType.SEQUENCE,
                null,
                Collections.unmodifiableList(copy),
                Collections.<String, ConfigNode>emptyMap());
    }

    public static ConfigNode mapping(Map<String, ? extends ConfigNode> values) {
        Map<String, ConfigNode> copy = new LinkedHashMap<String, ConfigNode>();
        for (Map.Entry<String, ? extends ConfigNode> entry :
                Objects.requireNonNull(values, "values").entrySet()) {
            String key = Objects.requireNonNull(entry.getKey(), "key");
            if (key.trim().isEmpty()) {
                throw new IllegalArgumentException("key must not be blank");
            }
            copy.put(key, Objects.requireNonNull(entry.getValue(), "value"));
        }
        return new ImmutableNode(
                ConfigNodeType.MAPPING,
                null,
                Collections.<ConfigNode>emptyList(),
                Collections.unmodifiableMap(copy));
    }

    private static final class ImmutableNode implements ConfigNode {
        private final ConfigNodeType type;
        private final String scalar;
        private final List<ConfigNode> sequence;
        private final Map<String, ConfigNode> mapping;

        private ImmutableNode(
                ConfigNodeType type,
                String scalar,
                List<ConfigNode> sequence,
                Map<String, ConfigNode> mapping) {
            this.type = type;
            this.scalar = scalar;
            this.sequence = sequence;
            this.mapping = mapping;
        }

        @Override
        public ConfigNodeType type() {
            return type;
        }

        @Override
        public Optional<String> scalar() {
            return Optional.ofNullable(scalar);
        }

        @Override
        public List<ConfigNode> sequence() {
            return sequence;
        }

        @Override
        public Map<String, ConfigNode> mapping() {
            return mapping;
        }
    }
}
