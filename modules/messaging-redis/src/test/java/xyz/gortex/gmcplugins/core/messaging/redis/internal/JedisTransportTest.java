// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.messaging.redis.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.Test;
import xyz.gortex.gmcplugins.core.config.SecretValue;
import xyz.gortex.gmcplugins.core.messaging.MessagingStatus;
import xyz.gortex.gmcplugins.core.messaging.internal.MessagingSettings;
import xyz.gortex.gmcplugins.core.messaging.spi.MessageTransport;
import xyz.gortex.gmcplugins.core.messaging.spi.TransportListener;

/**
 * Drives real Jedis code against {@link RespTestServer}. The {@code minimalJedisTest} task runs this
 * class without {@code org.json} on the class path. {@code redis-authx-core} cannot be dropped:
 * {@code JedisPubSubBase} references its {@code Token} class.
 */
class JedisTransportTest {
    private static final Optional<SecretValue> PASSWORD = Optional.of(SecretValue.of("s3cret".toCharArray()));

    @Test
    void authenticatesSelectsTheDatabaseAndExchangesFrames() throws Exception {
        try (RespTestServer server = new RespTestServer("gcore", "s3cret")) {
            try (RedisLink probe = new JedisConnector(redis(server), PASSWORD, "gcore-probe").open()) {
                probe.publish("gcore:main:all", "probe");
            }
            Listener a = new Listener();
            Listener b = new Listener();
            MessageTransport first = transport(server, "a", PASSWORD);
            MessageTransport second = transport(server, "b", PASSWORD);
            first.start(Arrays.asList("gcore:main:all", "gcore:main:server:a"), a);
            second.start(Arrays.asList("gcore:main:all", "gcore:main:server:b"), b);
            try {
                await(() -> first.status() == MessagingStatus.UP && second.status() == MessagingStatus.UP);
                first.publish("gcore:main:server:b", "to-b").toCompletableFuture().get(5, TimeUnit.SECONDS);
                first.publish("gcore:main:all", "to-all").toCompletableFuture().get(5, TimeUnit.SECONDS);
                await(() -> b.frames.size() == 2 && a.frames.size() == 1);
                assertEquals(Arrays.asList("to-b", "to-all"), b.frames);
                assertEquals(Arrays.asList("to-all"), a.frames);
                assertTrue(server.commands.contains(Arrays.asList("AUTH", "gcore", "s3cret")), server.commands::toString);
                assertTrue(server.commands.contains(Arrays.asList("SELECT", "2")), server.commands::toString);

                server.dropConnections();
                await(() -> second.status() != MessagingStatus.UP);
                await(() -> second.status() == MessagingStatus.UP);
                first.publish("gcore:main:server:b", "after-restart").toCompletableFuture().get(5, TimeUnit.SECONDS);
                await(() -> b.frames.contains("after-restart"));
            } finally {
                first.close(Duration.ofSeconds(1));
                second.close(Duration.ofSeconds(1));
            }
        }
    }

    @Test
    void wrongPasswordKeepsTheTransportDown() throws Exception {
        try (RespTestServer server = new RespTestServer("gcore", "s3cret")) {
            assertThrows(Exception.class, () -> new JedisConnector(redis(server), Optional.of(
                    SecretValue.of("wrong".toCharArray())), "gcore-a").open());
            MessageTransport transport = transport(server, "a", Optional.<SecretValue>empty());
            transport.start(Arrays.asList("gcore:main:all"), new Listener());
            Thread.sleep(200);
            assertEquals(MessagingStatus.DOWN, transport.status());
            transport.close(Duration.ofSeconds(1));
        }
    }

    @Test
    void optionalJedisDependenciesAreAbsentInTheMinimalRun() {
        if (Boolean.getBoolean("gcore.test.minimalJedis")) {
            assertThrows(ClassNotFoundException.class, () -> Class.forName("org.json.JSONObject"));
        }
    }

    private static MessagingSettings.Redis redis(RespTestServer server) {
        return new MessagingSettings.Redis("127.0.0.1", server.port(), "gcore", "${SECRET:redis}", 2, false);
    }

    private static MessageTransport transport(RespTestServer server, String id, Optional<SecretValue> password) {
        MessagingSettings settings = MessagingSettings.builder().serverId(id)
                .transport(MessagingSettings.Transport.REDIS).secret("${SECRET:network}")
                .redis(redis(server)).build();
        return new RedisTransportFactory().create(settings, password);
    }

    private static void await(BooleanSupplier condition) throws InterruptedException {
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > until) {
                throw new AssertionError("condition not reached");
            }
            Thread.sleep(5);
        }
    }

    private static final class Listener implements TransportListener {
        final List<String> frames = new CopyOnWriteArrayList<String>();

        @Override
        public void onFrame(String channel, String frame) {
            frames.add(frame);
        }

        @Override
        public void onStatus(MessagingStatus status) {
        }
    }
}
