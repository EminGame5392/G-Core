// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.messaging.redis.internal;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;
import xyz.gortex.gmcplugins.core.messaging.MessagingStatus;
import xyz.gortex.gmcplugins.core.messaging.internal.DefaultMessagingService;
import xyz.gortex.gmcplugins.core.messaging.MessagingException;
import xyz.gortex.gmcplugins.core.messaging.spi.MessageTransport;
import xyz.gortex.gmcplugins.core.messaging.spi.TransportListener;

/**
 * Redis Pub/Sub transport with two daemon threads: a subscriber that reconnects with exponential
 * backoff (1–30 s) and a publisher that drains a bounded queue. Callers are never blocked:
 * {@link #publish} only enqueues, and frames sent while Redis is unreachable fail with
 * {@code MSG_UNAVAILABLE} instead of waiting (at-most-once delivery).
 */
final class RedisTransport implements MessageTransport {
    static final long MIN_BACKOFF_MILLIS = 1_000L;
    static final long MAX_BACKOFF_MILLIS = 30_000L;
    private static final long IDLE_POLL_MILLIS = 1_000L;
    private static final Outbound POISON = new Outbound("", "");

    private final RedisConnector connector;
    private final BlockingQueue<Outbound> queue;
    private final long minBackoff;
    private final long maxBackoff;
    private final LongSupplier clock;
    private final Object pause = new Object();
    private final Object statusLock = new Object();
    private volatile TransportListener listener;
    private volatile boolean closed;
    private volatile boolean subscriberUp;
    private volatile boolean publisherUp;
    private volatile RedisLink subscriberLink;
    private MessagingStatus reported = MessagingStatus.DOWN;
    private Thread subscriber;
    private Thread publisher;

    RedisTransport(RedisConnector connector, int queueCapacity) {
        this(connector, queueCapacity, MIN_BACKOFF_MILLIS, MAX_BACKOFF_MILLIS,
                () -> TimeUnit.NANOSECONDS.toMillis(System.nanoTime()));
    }

    RedisTransport(RedisConnector connector, int queueCapacity, long minBackoff, long maxBackoff,
            LongSupplier clock) {
        if (queueCapacity < 1 || minBackoff < 1 || maxBackoff < minBackoff) {
            throw new IllegalArgumentException("Invalid transport limits");
        }
        this.connector = Objects.requireNonNull(connector, "connector");
        this.queue = new LinkedBlockingQueue<Outbound>(queueCapacity);
        this.minBackoff = minBackoff;
        this.maxBackoff = maxBackoff;
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public synchronized void start(List<String> channels, TransportListener value) {
        if (listener != null || closed) {
            throw new IllegalStateException("Redis transport is already started");
        }
        if (channels.isEmpty()) {
            throw new IllegalArgumentException("channels");
        }
        List<String> names = Collections.unmodifiableList(new ArrayList<String>(channels));
        listener = Objects.requireNonNull(value, "listener");
        subscriber = thread("gcore-redis-subscriber", () -> subscribeLoop(names));
        publisher = thread("gcore-redis-publisher", this::publishLoop);
        subscriber.start();
        publisher.start();
    }

    @Override
    public CompletionStage<Void> publish(String channel, String frame) {
        Outbound item = new Outbound(Objects.requireNonNull(channel, "channel"), Objects.requireNonNull(frame, "frame"));
        if (closed) {
            item.fail(MessagingException.CLOSED);
        } else if (listener == null) {
            item.fail(MessagingException.UNAVAILABLE);
        } else if (!queue.offer(item)) {
            item.fail(MessagingException.QUEUE_FULL);
        } else if (closed && queue.remove(item)) {
            item.fail(MessagingException.CLOSED);
        }
        return item.future;
    }

    @Override
    public MessagingStatus status() {
        if (closed) {
            return MessagingStatus.DOWN;
        }
        if (subscriberUp && publisherUp) {
            return MessagingStatus.UP;
        }
        return subscriberUp || publisherUp ? MessagingStatus.DEGRADED : MessagingStatus.DOWN;
    }

    @Override
    public void close(Duration grace) {
        Thread subscriberThread;
        Thread publisherThread;
        synchronized (this) {
            if (closed) {
                return;
            }
            closed = true;
            subscriberThread = subscriber;
            publisherThread = publisher;
        }
        synchronized (pause) {
            pause.notifyAll();
        }
        RedisLink link = subscriberLink;
        if (link != null) {
            link.unsubscribe();
        }
        queue.offer(POISON);
        long graceMillis = Math.max(0L, grace.toMillis());
        join(publisherThread, graceMillis);
        join(subscriberThread, graceMillis);
        link = subscriberLink;
        if (link != null) {
            link.close();
        }
        failQueued();
    }

    private void subscribeLoop(List<String> channels) {
        long delay = minBackoff;
        while (!closed) {
            boolean[] connected = {false};
            RedisLink link = null;
            try {
                link = connector.open();
                subscriberLink = link;
                if (!closed) {
                    link.subscribe(channels, new RedisLink.Subscriber() {
                        @Override
                        public void subscribed() {
                            connected[0] = true;
                            subscriberUp = true;
                            reportStatus();
                        }

                        @Override
                        public void message(String channel, String message) {
                            try {
                                listener.onFrame(channel, message);
                            } catch (RuntimeException ignored) {
                                // A listener failure must not break the subscription.
                            }
                        }
                    });
                }
            } catch (Exception | LinkageError failure) {
                // Unreachable, rejected or broken connection: reconnect after the backoff.
            } finally {
                subscriberLink = null;
                if (link != null) {
                    link.close();
                }
                subscriberUp = false;
                reportStatus();
            }
            if (connected[0]) {
                delay = minBackoff;
            }
            sleep(delay);
            delay = Math.min(delay * 2, maxBackoff);
        }
    }

    private void publishLoop() {
        RedisLink link = null;
        long delay = minBackoff;
        long retryAt = 0L;
        try {
            while (!closed) {
                if (link == null && clock.getAsLong() >= retryAt) {
                    link = connect();
                    if (link == null) {
                        retryAt = clock.getAsLong() + delay;
                        delay = Math.min(delay * 2, maxBackoff);
                    } else {
                        delay = minBackoff;
                    }
                }
                long wait = link == null ? Math.max(1L, retryAt - clock.getAsLong()) : IDLE_POLL_MILLIS;
                Outbound next = queue.poll(wait, TimeUnit.MILLISECONDS);
                if (next == null || next == POISON) {
                    continue;
                }
                if (link == null) {
                    next.fail(MessagingException.UNAVAILABLE);
                    continue;
                }
                if (send(link, next)) {
                    continue;
                }
                // The connection broke, possibly after idling: reconnect once at once and retry.
                link.close();
                link = connect();
                if (link != null && send(link, next)) {
                    continue;
                }
                if (link != null) {
                    link.close();
                    link = null;
                    publisherUp = false;
                    reportStatus();
                }
                next.fail(MessagingException.UNAVAILABLE);
                retryAt = clock.getAsLong() + delay;
                delay = Math.min(delay * 2, maxBackoff);
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } finally {
            if (link != null) {
                link.close();
            }
            publisherUp = false;
            failQueued();
        }
    }

    private RedisLink connect() {
        try {
            RedisLink link = connector.open();
            publisherUp = true;
            reportStatus();
            return link;
        } catch (Exception | LinkageError failure) {
            publisherUp = false;
            reportStatus();
            return null;
        }
    }

    private static boolean send(RedisLink link, Outbound item) {
        try {
            link.publish(item.channel, item.frame);
            item.future.complete(null);
            return true;
        } catch (Exception | LinkageError failure) {
            return false;
        }
    }

    private void failQueued() {
        Outbound item;
        while ((item = queue.poll()) != null) {
            if (item != POISON) {
                item.fail(MessagingException.CLOSED);
            }
        }
    }

    private void reportStatus() {
        TransportListener current = listener;
        MessagingStatus status = status();
        synchronized (statusLock) {
            if (status == reported || current == null) {
                return;
            }
            reported = status;
            try {
                current.onStatus(status);
            } catch (RuntimeException ignored) {
                // Status reporting is advisory.
            }
        }
    }

    private void sleep(long millis) {
        long until = clock.getAsLong() + millis;
        synchronized (pause) {
            long left;
            while (!closed && (left = until - clock.getAsLong()) > 0) {
                try {
                    pause.wait(left);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }
    }

    private static Thread thread(String name, Runnable body) {
        Thread thread = new Thread(body, name);
        thread.setDaemon(true);
        return thread;
    }

    private static void join(Thread thread, long millis) {
        if (thread == null) {
            return;
        }
        try {
            thread.join(Math.max(1L, millis));
            if (thread.isAlive()) {
                thread.interrupt();
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    private static final class Outbound {
        private final String channel;
        private final String frame;
        private final CompletableFuture<Void> future = new CompletableFuture<Void>();

        private Outbound(String channel, String frame) {
            this.channel = channel;
            this.frame = frame;
        }

        private void fail(String code) {
            future.completeExceptionally(DefaultMessagingService.error(code));
        }
    }
}
