// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.localization.internal;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import net.kyori.adventure.text.minimessage.MiniMessage;
import xyz.gortex.gmcplugins.core.config.ConfigNode;
import xyz.gortex.gmcplugins.core.config.ConfigNodeType;
import xyz.gortex.gmcplugins.core.localization.MessageKey;
import xyz.gortex.gmcplugins.core.result.GCoreProblem;
import xyz.gortex.gmcplugins.core.result.GCoreResult;

/** Validates one locale pack and retains strict MiniMessage templates. */
public final class LocalePackCompiler {
    private final MiniMessage miniMessage = MiniMessage.builder().strict(true).build();

    public GCoreResult<LocalePack> compile(LocalePackId id, ConfigNode root) {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(root, "root");
        if (root.type() != ConfigNodeType.MAPPING) {
            return failure();
        }
        Map<String, String> templates = new LinkedHashMap<String, String>();
        for (Map.Entry<String, ConfigNode> entry : root.mapping().entrySet()) {
            ConfigNode node = entry.getValue();
            if (node.type() != ConfigNodeType.SCALAR) {
                return failure();
            }
            try {
                MessageKey.of(id.namespace(), entry.getKey());
                miniMessage.deserializeToTree(node.scalar().get());
            } catch (RuntimeException error) {
                return failure();
            }
            templates.put(entry.getKey(), node.scalar().get());
        }
        return GCoreResult.success(new LocalePack(id, templates));
    }

    private static GCoreResult<LocalePack> failure() {
        return GCoreResult.failure(GCoreProblem.of(
                "LOCALIZATION_PACK_INVALID", "gcore.error.localization.pack-invalid"));
    }

    static final class LocalePack {
        private final LocalePackId id;
        private final Map<String, String> templates;

        private LocalePack(LocalePackId id, Map<String, String> templates) {
            this.id = id;
            this.templates = Collections.unmodifiableMap(
                    new LinkedHashMap<String, String>(templates));
        }

        LocalePackId id() {
            return id;
        }

        Map<String, String> templates() {
            return templates;
        }
    }
}
