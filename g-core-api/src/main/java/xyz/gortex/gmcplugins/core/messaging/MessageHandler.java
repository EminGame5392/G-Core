// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.messaging;

/**
 * Receives messages of one type. An exception is isolated and reported as a diagnostic.
 *
 * @param <T> payload class
 */
@FunctionalInterface
public interface MessageHandler<T> {
    void handle(MessageContext context, T payload) throws Exception;
}
