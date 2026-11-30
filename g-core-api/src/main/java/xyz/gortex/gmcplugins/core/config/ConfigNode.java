// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.config;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Platform-neutral representation of parsed configuration data. */
public interface ConfigNode {
    ConfigNodeType type();

    Optional<String> scalar();

    List<ConfigNode> sequence();

    Map<String, ConfigNode> mapping();
}
