// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.messaging.spi;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletionStage;
import xyz.gortex.gmcplugins.core.messaging.MessagingStatus;

/**
 * Network transport of signed text frames. A transport knows nothing about types, signatures
 * or limits; it must never block the caller and must bound its outbound queue.
 */
public interface MessageTransport {
    /**
     * Subscribes to the channels and starts connecting in the background.
     *
     * @param channels channels to receive
     * @param listener receiver of frames and status changes; must not be blocked for long
     */
    void start(List<String> channels, TransportListener listener);

    /**
     * Queues a frame for publication.
     *
     * @param channel destination channel
     * @param frame ASCII frame
     * @return completes when the frame is written; fails with
     *     {@link xyz.gortex.gmcplugins.core.messaging.MessagingException} codes
     *     {@code MSG_UNAVAILABLE}, {@code MSG_QUEUE_FULL} or {@code MSG_CLOSED}
     */
    CompletionStage<Void> publish(String channel, String frame);

    MessagingStatus status();

    /**
     * Stops the transport; queued frames fail with {@code MSG_CLOSED}.
     *
     * @param grace time to finish the frame being written
     */
    void close(Duration grace);
}
