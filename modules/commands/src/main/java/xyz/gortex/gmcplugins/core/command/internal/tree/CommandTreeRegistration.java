// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.command.internal.tree;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import xyz.gortex.gmcplugins.core.command.CommandDefinition;
import xyz.gortex.gmcplugins.core.command.CommandRegistration;

/** Removes exactly the immutable definition published by this registration. */
public final class CommandTreeRegistration implements CommandRegistration {
    private final CommandDefinition definition;
    private final Runnable closeAction;
    private final AtomicBoolean closed = new AtomicBoolean();

    CommandTreeRegistration(CommandDefinition definition, Runnable closeAction) {
        this.definition = Objects.requireNonNull(definition, "definition");
        this.closeAction = Objects.requireNonNull(closeAction, "closeAction");
    }

    @Override public CommandDefinition definition() { return definition; }

    @Override
    public void close() {
        if (closed.compareAndSet(false, true)) closeAction.run();
    }
}
