// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.messaging.redis.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.time.Duration;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import redis.clients.jedis.JedisClientConfig;
import redis.clients.jedis.SslVerifyMode;
import xyz.gortex.gmcplugins.core.config.SecretValue;
import xyz.gortex.gmcplugins.core.messaging.MessagingException;
import xyz.gortex.gmcplugins.core.messaging.MessagingStatus;
import xyz.gortex.gmcplugins.core.messaging.internal.MessagingSettings;
import xyz.gortex.gmcplugins.core.messaging.spi.TransportListener;

class RedisTransportTest {
    private static final List<String> CHANNELS = Arrays.asList("gcore:main:all", "gcore:main:server:a");

    private final FakeRedis redis = new FakeRedis();
    private final Listener listener = new Listener();
    private RedisTransport transport;

    @AfterEach
    void close() {
        if (transport != null) {
            transport.close(Duration.ofSeconds(1));
        }
    }

    private RedisTransport start(int capacity) {
        transport = new RedisTransport(redis, capacity, 5, 20,
                () -> TimeUnit.NANOSECONDS.toMillis(System.nanoTime()));
        transport.start(CHANNELS, listener);
        return transport;
    }

    @Test
    void publishesReceivesAndResubscribesAfterABrokenConnection() throws Exception {
        start(8);
        await(() -> transport.status() == MessagingStatus.UP);
        get(transport.publish("gcore:main:all", "f1"));
        assertEquals(Collections.singletonList("gcore:main:all|f1"), redis.published);

        FakeRedis.Link first = redis.subscription;
        first.deliver("gcore:main:all", "boom");
        first.deliver("gcore:main:all", "in");
        assertEquals(Arrays.asList("boom", "in"), listener.frames);
        first.breakConnection();
        await(() -> redis.subscription != first && redis.subscription != null
                && transport.status() == MessagingStatus.UP);
        redis.subscription.deliver("gcore:main:server:a", "again");
        assertEquals("again", listener.frames.get(2));
        assertTrue(listener.statuses.contains(MessagingStatus.DEGRADED), listener.statuses::toString);
        assertTrue(first.closed);
        assertEquals(CHANNELS, redis.subscription.channels);

        assertThrows(IllegalStateException.class, () -> transport.start(CHANNELS, listener));
    }

    @Test
    void unreachableRedisFailsFastAndRecovers() throws Exception {
        redis.reachable = false;
        start(8);
        await(() -> redis.opens.get() >= 4);
        assertEquals(MessagingStatus.DOWN, transport.status());
        assertEquals(MessagingException.UNAVAILABLE, failure(transport.publish("c", "x")));
        redis.reachable = true;
        await(() -> transport.status() == MessagingStatus.UP);
        get(transport.publish("c", "y"));
        assertEquals(Collections.singletonList("c|y"), redis.published);
    }

    @Test
    void brokenIdleConnectionIsReplacedOnceBeforeFailing() throws Exception {
        start(8);
        await(() -> transport.status() == MessagingStatus.UP);
        redis.failNextPublishes.set(1);
        get(transport.publish("c", "retried"));
        assertEquals(Collections.singletonList("c|retried"), redis.published);

        redis.failNextPublishes.set(2);
        assertEquals(MessagingException.UNAVAILABLE, failure(transport.publish("c", "lost")));
        await(() -> transport.status() == MessagingStatus.UP);
        get(transport.publish("c", "after"));
        assertEquals(Arrays.asList("c|retried", "c|after"), redis.published);
    }

    @Test
    void fullQueueAndClosingFailFramesExplicitly() throws Exception {
        RedisTransport idle = new RedisTransport(redis, 1);
        assertEquals(MessagingException.UNAVAILABLE, failure(idle.publish("c", "early")));
        idle.close(Duration.ZERO);
        assertEquals(MessagingException.CLOSED, failure(idle.publish("c", "late")));

        start(1);
        await(() -> transport.status() == MessagingStatus.UP);
        redis.gate = new CountDownLatch(1);
        CompletionStage<Void> writing = transport.publish("c", "1");
        await(() -> redis.waiting.get() == 1);
        CompletionStage<Void> queued = transport.publish("c", "2");
        assertEquals(MessagingException.QUEUE_FULL, failure(transport.publish("c", "3")));
        new Thread(() -> {
            sleepQuietly(100);
            redis.gate.countDown();
        }).start();
        transport.close(Duration.ofSeconds(2));
        transport.close(Duration.ofSeconds(2));
        get(writing);
        assertEquals(MessagingException.CLOSED, failure(queued));
        assertEquals(MessagingException.CLOSED, failure(transport.publish("c", "4")));
        assertEquals(MessagingStatus.DOWN, transport.status());
        assertTrue(redis.subscription.closed);
    }

    @Test
    void rejectsInvalidArguments() {
        assertThrows(IllegalArgumentException.class, () -> new RedisTransport(redis, 0));
        assertThrows(IllegalArgumentException.class, () -> new RedisTransport(redis, 1, 10, 5, () -> 0L));
        assertThrows(IllegalArgumentException.class,
                () -> new RedisTransport(redis, 1).start(Collections.<String>emptyList(), listener));
    }

    @Test
    void jedisConfigurationCarriesCredentialsDatabaseAndVerifiedTls() {
        MessagingSettings.Redis plain = new MessagingSettings.Redis("redis.local", 6380, "", "", 3, false);
        JedisClientConfig config = JedisConnector.config(plain, Optional.<SecretValue>empty(), "gcore-a");
        assertEquals(3, config.getDatabase());
        assertEquals("gcore-a", config.getClientName());
        assertEquals(null, config.getUser());
        assertEquals(null, config.getPassword());
        assertEquals(null, config.getSslOptions());
        assertEquals(JedisConnector.CONNECT_TIMEOUT_MILLIS, config.getConnectionTimeoutMillis());

        MessagingSettings.Redis secure = new MessagingSettings.Redis("redis.local", 6380, "gcore", "${SECRET:r}",
                0, true);
        JedisClientConfig tls = JedisConnector.config(secure,
                Optional.of(SecretValue.of("pw".toCharArray())), "gcore-a");
        assertEquals("gcore", tls.getUser());
        assertEquals("pw", tls.getPassword());
        assertEquals(SslVerifyMode.FULL, tls.getSslOptions().getSslVerifyMode());
    }

    @Test
    void factoryBuildsATransportThatFailsAgainstAClosedPort() throws Exception {
        MessagingSettings settings = MessagingSettings.builder().serverId("a")
                .transport(MessagingSettings.Transport.REDIS).secret("${SECRET:n}")
                .redis(new MessagingSettings.Redis("127.0.0.1", 1, "", "", 0, false)).build();
        transport = (RedisTransport) new RedisTransportFactory().create(settings, Optional.<SecretValue>empty());
        assertThrows(Exception.class, () -> new JedisConnector(settings.redis(), Optional.<SecretValue>empty(),
                "gcore-a").open());
        transport.start(CHANNELS, listener);
        assertEquals(MessagingException.UNAVAILABLE, failure(transport.publish("c", "x")));
        assertEquals(MessagingStatus.DOWN, transport.status());
    }

    private static void await(BooleanSupplier condition) throws InterruptedException {
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > until) {
                throw new AssertionError("condition not reached");
            }
            Thread.sleep(2);
        }
    }

    private static void sleepQuietly(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    private static void get(CompletionStage<Void> stage) throws Exception {
        stage.toCompletableFuture().get(5, TimeUnit.SECONDS);
    }

    private static String failure(CompletionStage<Void> stage) {
        ExecutionException failure = assertThrows(ExecutionException.class,
                () -> stage.toCompletableFuture().get(10, TimeUnit.SECONDS));
        return ((MessagingException) failure.getCause()).code();
    }

    private static final class Listener implements TransportListener {
        final List<String> frames = new CopyOnWriteArrayList<String>();
        final List<MessagingStatus> statuses = new CopyOnWriteArrayList<MessagingStatus>();

        @Override
        public void onFrame(String channel, String frame) {
            frames.add(frame);
            if ("boom".equals(frame)) {
                throw new IllegalStateException("listener failure");
            }
        }

        @Override
        public void onStatus(MessagingStatus status) {
            statuses.add(status);
            if (status == MessagingStatus.DEGRADED) {
                throw new IllegalStateException("status listener failure");
            }
        }
    }

    /** In-memory stand-in for a Redis server. */
    static final class FakeRedis implements RedisConnector {
        final AtomicInteger opens = new AtomicInteger();
        final AtomicInteger failNextPublishes = new AtomicInteger();
        final AtomicInteger waiting = new AtomicInteger();
        final List<String> published = new CopyOnWriteArrayList<String>();
        volatile boolean reachable = true;
        volatile CountDownLatch gate;
        volatile Link subscription;

        @Override
        public RedisLink open() throws IOException {
            opens.incrementAndGet();
            if (!reachable) {
                throw new IOException("unreachable");
            }
            return new Link();
        }

        final class Link implements RedisLink {
            private final CountDownLatch end = new CountDownLatch(1);
            volatile boolean closed;
            volatile boolean broken;
            volatile List<String> channels;
            private volatile Subscriber subscriber;

            @Override
            public void publish(String channel, String message) throws Exception {
                if (failNextPublishes.get() > 0 && failNextPublishes.getAndDecrement() > 0) {
                    throw new IOException("broken pipe");
                }
                CountDownLatch current = gate;
                if (current != null) {
                    waiting.incrementAndGet();
                    current.await();
                }
                published.add(channel + '|' + message);
            }

            @Override
            public void subscribe(List<String> names, Subscriber value) throws Exception {
                channels = names;
                subscriber = value;
                subscription = this;
                value.subscribed();
                end.await();
                if (broken) {
                    throw new IOException("connection reset");
                }
            }

            void deliver(String channel, String message) {
                subscriber.message(channel, message);
            }

            void breakConnection() {
                broken = true;
                end.countDown();
            }

            @Override
            public void unsubscribe() {
                end.countDown();
            }

            @Override
            public void close() {
                closed = true;
                end.countDown();
            }
        }
    }
}
