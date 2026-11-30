// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.config.internal.yaml;

import java.io.StringReader;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.nodes.MappingNode;
import org.yaml.snakeyaml.nodes.Node;
import org.yaml.snakeyaml.nodes.NodeTuple;
import org.yaml.snakeyaml.nodes.ScalarNode;
import org.yaml.snakeyaml.nodes.SequenceNode;
import org.yaml.snakeyaml.nodes.Tag;
import xyz.gortex.gmcplugins.core.config.ConfigNode;
import xyz.gortex.gmcplugins.core.config.ConfigNodes;
import xyz.gortex.gmcplugins.core.result.GCoreProblem;
import xyz.gortex.gmcplugins.core.result.GCoreResult;

/** Composes UTF-8 YAML into a bounded immutable tree without object construction. */
public final class SafeYamlReader {
    private static final Set<Tag> SCALAR_TAGS = Collections.unmodifiableSet(
            new java.util.HashSet<Tag>(Arrays.asList(
                    Tag.STR, Tag.INT, Tag.FLOAT, Tag.BOOL, Tag.NULL, Tag.TIMESTAMP)));

    public GCoreResult<ConfigNode> read(byte[] input, YamlSecurityLimits limits) {
        Objects.requireNonNull(input, "input");
        YamlSecurityLimits checkedLimits = Objects.requireNonNull(limits, "limits");
        if (input.length > checkedLimits.maxFileBytes()) {
            return parseFailure();
        }
        try {
            String yamlText = decodeUtf8(input);
            LoaderOptions options = loaderOptions(checkedLimits);
            Node root = new Yaml(options).compose(new StringReader(yamlText));
            if (root == null) {
                return GCoreResult.success(ConfigNodes.nullNode());
            }
            ConversionState state = new ConversionState(checkedLimits);
            return GCoreResult.success(convert(root, 1, state));
        } catch (RuntimeException | CharacterCodingException error) {
            return parseFailure();
        }
    }

    private static LoaderOptions loaderOptions(YamlSecurityLimits limits) {
        LoaderOptions options = new LoaderOptions();
        options.setAllowDuplicateKeys(false);
        options.setWarnOnDuplicateKeys(false);
        options.setAllowRecursiveKeys(false);
        options.setMaxAliasesForCollections(limits.maxAliases());
        options.setNestingDepthLimit(limits.maxDepth());
        options.setCodePointLimit(limits.maxFileBytes());
        options.setMergeOnCompose(false);
        options.setTagInspector(tag -> SCALAR_TAGS.contains(tag)
                || Tag.SEQ.equals(tag)
                || Tag.MAP.equals(tag));
        return options;
    }

    private static String decodeUtf8(byte[] input) throws CharacterCodingException {
        CharBuffer decoded = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(input));
        return decoded.toString();
    }

    private static ConfigNode convert(Node node, int depth, ConversionState state) {
        state.enter(node, depth);
        try {
            if (node instanceof ScalarNode) {
                ScalarNode scalar = (ScalarNode) node;
                requireScalarTag(scalar.getTag());
                if (scalar.getValue().length() > state.limits.maxScalarCharacters()) {
                    throw new IllegalArgumentException("scalar limit exceeded");
                }
                return Tag.NULL.equals(scalar.getTag())
                        ? ConfigNodes.nullNode()
                        : ConfigNodes.scalar(scalar.getValue());
            }
            if (node instanceof SequenceNode && Tag.SEQ.equals(node.getTag())) {
                List<ConfigNode> values = new java.util.ArrayList<ConfigNode>();
                for (Node child : ((SequenceNode) node).getValue()) {
                    values.add(convert(child, depth + 1, state));
                }
                return ConfigNodes.sequence(values);
            }
            if (node instanceof MappingNode && Tag.MAP.equals(node.getTag())) {
                Map<String, ConfigNode> values = new LinkedHashMap<String, ConfigNode>();
                for (NodeTuple tuple : ((MappingNode) node).getValue()) {
                    Node keyNode = tuple.getKeyNode();
                    if (!(keyNode instanceof ScalarNode) || !Tag.STR.equals(keyNode.getTag())) {
                        throw new IllegalArgumentException("mapping key must be a string");
                    }
                    state.countKey(keyNode, depth + 1);
                    String key = ((ScalarNode) keyNode).getValue();
                    if (key.length() > state.limits.maxScalarCharacters()) {
                        throw new IllegalArgumentException("scalar limit exceeded");
                    }
                    if (values.put(key, convert(tuple.getValueNode(), depth + 1, state)) != null) {
                        throw new IllegalArgumentException("duplicate key");
                    }
                }
                return ConfigNodes.mapping(values);
            }
            throw new IllegalArgumentException("unsupported YAML node");
        } finally {
            state.leave(node);
        }
    }

    private static void requireScalarTag(Tag tag) {
        if (!SCALAR_TAGS.contains(tag)) {
            throw new IllegalArgumentException("unsupported scalar tag");
        }
    }

    private static GCoreResult<ConfigNode> parseFailure() {
        return GCoreResult.failure(GCoreProblem.of("CONFIG_PARSE", "gcore.error.config.parse"));
    }

    private static final class ConversionState {
        private final YamlSecurityLimits limits;
        private final Map<Node, Boolean> visiting = new IdentityHashMap<Node, Boolean>();
        private int nodes;

        private ConversionState(YamlSecurityLimits limits) {
            this.limits = limits;
        }

        private void enter(Node node, int depth) {
            if (depth > limits.maxDepth()) {
                throw new IllegalArgumentException("depth limit exceeded");
            }
            countNode();
            if (visiting.put(node, Boolean.TRUE) != null) {
                throw new IllegalArgumentException("recursive YAML graph");
            }
        }

        private void countKey(Node node, int depth) {
            if (depth > limits.maxDepth()) {
                throw new IllegalArgumentException("depth limit exceeded");
            }
            countNode();
        }

        private void countNode() {
            nodes++;
            if (nodes > limits.maxNodes()) {
                throw new IllegalArgumentException("node limit exceeded");
            }
        }

        private void leave(Node node) {
            visiting.remove(node);
        }
    }
}
