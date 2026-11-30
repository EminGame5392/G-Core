// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.config.internal.yaml;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Objects;
import xyz.gortex.gmcplugins.core.config.ConfigNode;
import xyz.gortex.gmcplugins.core.config.ConfigNodeType;

/** Serializes a safe configuration tree without Java object tags. */
public final class SafeYamlWriter {
    public byte[] write(ConfigNode root) {
        StringBuilder yaml = new StringBuilder();
        writeBlock(Objects.requireNonNull(root, "root"), yaml, 0);
        if (yaml.length() == 0 || yaml.charAt(yaml.length() - 1) != '\n') {
            yaml.append('\n');
        }
        return yaml.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static void writeBlock(ConfigNode node, StringBuilder output, int indent) {
        if (node.type() == ConfigNodeType.MAPPING && !node.mapping().isEmpty()) {
            for (Map.Entry<String, ConfigNode> entry : node.mapping().entrySet()) {
                indent(output, indent);
                output.append(quote(entry.getKey())).append(':');
                writeAfterMarker(entry.getValue(), output, indent);
            }
            return;
        }
        if (node.type() == ConfigNodeType.SEQUENCE && !node.sequence().isEmpty()) {
            for (ConfigNode child : node.sequence()) {
                indent(output, indent);
                output.append('-');
                writeAfterMarker(child, output, indent);
            }
            return;
        }
        indent(output, indent);
        output.append(inline(node)).append('\n');
    }

    private static void writeAfterMarker(ConfigNode node, StringBuilder output, int indent) {
        if ((node.type() == ConfigNodeType.MAPPING && !node.mapping().isEmpty())
                || (node.type() == ConfigNodeType.SEQUENCE && !node.sequence().isEmpty())) {
            output.append('\n');
            writeBlock(node, output, indent + 2);
        } else {
            output.append(' ').append(inline(node)).append('\n');
        }
    }

    private static String inline(ConfigNode node) {
        if (node.type() == ConfigNodeType.NULL) {
            return "null";
        }
        if (node.type() == ConfigNodeType.SCALAR) {
            return quote(node.scalar().get());
        }
        if (node.type() == ConfigNodeType.SEQUENCE) {
            return "[]";
        }
        if (node.type() == ConfigNodeType.MAPPING) {
            return "{}";
        }
        throw new IllegalArgumentException("Unsupported config node type: " + node.type());
    }

    private static String quote(String value) {
        return '\'' + value.replace("'", "''") + '\'';
    }

    private static void indent(StringBuilder output, int spaces) {
        for (int index = 0; index < spaces; index++) {
            output.append(' ');
        }
    }
}
