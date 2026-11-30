// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.event;

/**
 * Receives local events. An exception is isolated and reported as {@code EVENT_HANDLER_FAILED}.
 *
 * @param <E> event class
 */
@FunctionalInterface
public interface EventHandler<E> {
    void handle(E event) throws Exception;
}
