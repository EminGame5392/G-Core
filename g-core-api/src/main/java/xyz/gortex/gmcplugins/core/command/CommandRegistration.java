// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.command;

/** Lifecycle handle for a registered command. */
public interface CommandRegistration extends AutoCloseable {
    CommandDefinition definition();

    @Override
    void close();
}
