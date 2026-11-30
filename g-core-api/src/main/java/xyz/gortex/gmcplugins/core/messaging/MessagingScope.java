// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.messaging;

import java.time.Duration;
import java.util.concurrent.CompletionStage;
import xyz.gortex.gmcplugins.core.event.EventDispatch;
import xyz.gortex.gmcplugins.core.event.Subscription;

/**
 * Messaging handle of one plugin. Closing the scope cancels its listeners and responders and
 * fails its pending requests with {@code MSG_CLOSED}. No method blocks.
 */
public interface MessagingScope extends AutoCloseable {
    String ownerId();

    /**
     * Sends a fire-and-forget message. The stage completes when the transport accepted the frame;
     * delivery is at most once and not acknowledged.
     *
     * @param target recipients
     * @param type message type
     * @param payload payload
     * @param <T> payload class
     * @return acceptance by the transport, or a {@link MessagingException}
     */
    <T> CompletionStage<Void> send(MessageTarget target, MessageType<T> type, T payload);

    /**
     * Sends a request to one server and waits for its response.
     *
     * @param serverId recipient server, may be this server
     * @param request request type
     * @param payload request payload
     * @param response expected response type
     * @param timeout deadline, at most the configured maximum
     * @param <Q> request payload class
     * @param <R> response payload class
     * @return response, or a {@link MessagingException}
     */
    <Q, R> CompletionStage<R> request(String serverId, MessageType<Q> request, Q payload,
            MessageType<R> response, Duration timeout);

    <T> Subscription listen(MessageType<T> type, EventDispatch dispatch, MessageHandler<T> handler);

    /**
     * Registers the single responder of a request type on this server.
     *
     * @throws IllegalStateException when another responder of the type is active
     */
    <Q, R> Subscription respond(MessageType<Q> request, MessageType<R> response,
            EventDispatch dispatch, MessageResponder<Q, R> responder);

    boolean closed();

    @Override
    void close();
}
