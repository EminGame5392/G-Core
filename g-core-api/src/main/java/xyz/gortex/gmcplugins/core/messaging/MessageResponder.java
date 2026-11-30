// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.messaging;

import java.util.concurrent.CompletionStage;

/**
 * Answers requests of one type. The returned stage must complete before the requester's
 * deadline; a failure reaches the requester as {@code MSG_REMOTE_FAILED} without details.
 *
 * @param <Q> request payload
 * @param <R> response payload
 */
@FunctionalInterface
public interface MessageResponder<Q, R> {
    CompletionStage<R> respond(MessageContext context, Q request) throws Exception;
}
