// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.command;

import java.util.List;
import java.util.Optional;

/** One immutable node in a typed command tree. */
public interface CommandNode {
    String name();

    Optional<ArgumentType<?>> argumentType();

    boolean optional();

    List<CommandNode> children();

    Optional<String> permission();

    Optional<CommandHandler> handler();

    Optional<SuggestionProvider> suggestionProvider();
}
