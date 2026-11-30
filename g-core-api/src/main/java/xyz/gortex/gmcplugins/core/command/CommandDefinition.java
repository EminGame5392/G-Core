// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.command;

import java.util.Set;

/** Immutable command registration model supplied by a consumer. */
public interface CommandDefinition {
    String namespace();

    String name();

    Set<String> aliases();

    CommandNode root();
}
