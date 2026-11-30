// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.messaging.internal;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import xyz.gortex.gmcplugins.core.messaging.MessagingException;
import xyz.gortex.gmcplugins.core.messaging.MessagingStatus;
import xyz.gortex.gmcplugins.core.messaging.spi.MessageTransport;
import xyz.gortex.gmcplugins.core.messaging.spi.TransportListener;

/** Synchronous in-memory Pub/Sub: a published frame reaches every subscriber, the sender included. */
final class FakeNetwork {
    final Map<String, List<TransportListener>> channels = new ConcurrentHashMap<String, List<TransportListener>>();
    final List<String> frames = new CopyOnWriteArrayList<String>();
    volatile boolean down;

    Transport transport() {
        return new Transport();
    }

    /** Delivers a raw frame, as an attacker with access to Redis could. */
    void inject(String channel, String frame) {
        for (TransportListener listener : channels.getOrDefault(channel, new ArrayList<TransportListener>())) {
            listener.onFrame(channel, frame);
        }
    }

    final class Transport implements MessageTransport {
        volatile boolean closed;
        volatile Duration closeGrace;
        private TransportListener listener;

        @Override
        public void start(List<String> names, TransportListener value) {
            listener = value;
            for (String name : names) {
                channels.computeIfAbsent(name, ignored -> new CopyOnWriteArrayList<TransportListener>()).add(value);
            }
            value.onStatus(MessagingStatus.UP);
        }

        @Override
        public CompletionStage<Void> publish(String channel, String frame) {
            CompletableFuture<Void> result = new CompletableFuture<Void>();
            if (closed || down) {
                result.completeExceptionally(DefaultMessagingService.error(
                        closed ? MessagingException.CLOSED : MessagingException.UNAVAILABLE));
                return result;
            }
            frames.add(frame);
            inject(channel, frame);
            result.complete(null);
            return result;
        }

        @Override
        public MessagingStatus status() {
            return down ? MessagingStatus.DOWN : MessagingStatus.UP;
        }

        @Override
        public void close(Duration grace) {
            closed = true;
            closeGrace = grace;
            for (List<TransportListener> list : channels.values()) {
                list.remove(listener);
            }
        }
    }
}
