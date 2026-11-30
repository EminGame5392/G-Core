// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.messaging.redis.internal;

import java.util.List;

/** One Redis connection, used either for publishing or for a single subscription. */
interface RedisLink extends AutoCloseable {
    /**
     * Publishes a message.
     *
     * @param channel channel
     * @param message message
     * @throws Exception when the connection is broken
     */
    void publish(String channel, String message) throws Exception;

    /**
     * Subscribes and blocks until {@link #unsubscribe()} or a connection failure.
     *
     * @param channels channels
     * @param subscriber receiver of the subscription confirmation and messages
     * @throws Exception when the connection is broken
     */
    void subscribe(List<String> channels, Subscriber subscriber) throws Exception;

    /** Ends a running {@link #subscribe} from another thread; never throws. */
    void unsubscribe();

    @Override
    void close();

    /** Receiver of subscription callbacks. */
    interface Subscriber {
        /** All channels are subscribed. */
        void subscribed();

        /**
         * Receives a message.
         *
         * @param channel channel
         * @param message message
         */
        void message(String channel, String message);
    }
}
