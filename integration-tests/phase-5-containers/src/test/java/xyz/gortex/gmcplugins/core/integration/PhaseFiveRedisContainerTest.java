// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.testcontainers.containers.GenericContainer;
import xyz.gortex.gmcplugins.core.config.SecretValue;
import xyz.gortex.gmcplugins.core.event.EventDispatch;
import xyz.gortex.gmcplugins.core.event.internal.DispatchExecutors;
import xyz.gortex.gmcplugins.core.messaging.MessageCodec;
import xyz.gortex.gmcplugins.core.messaging.MessageTarget;
import xyz.gortex.gmcplugins.core.messaging.MessageType;
import xyz.gortex.gmcplugins.core.messaging.MessagingScope;
import xyz.gortex.gmcplugins.core.messaging.MessagingStatus;
import xyz.gortex.gmcplugins.core.messaging.internal.DefaultMessagingService;
import xyz.gortex.gmcplugins.core.messaging.internal.MessagingSettings;
import xyz.gortex.gmcplugins.core.messaging.redis.internal.RedisTransportFactory;
import xyz.gortex.gmcplugins.core.messaging.spi.PlayerPresence;
import xyz.gortex.gmcplugins.core.result.GCoreProblem;
import xyz.gortex.gmcplugins.core.result.GCoreResult;

/**
 * Two messaging services over Redis 7 with an ACL user that may only publish and subscribe to
 * {@code gcore:*} channels — the minimal rights documented for operators.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class PhaseFiveRedisContainerTest {
    private static final String NETWORK_SECRET = "container-network-secret-0123456789ab";
    private static final String REDIS_PASSWORD = "gcore-container-password";
    private static final MessageCodec<String> TEXT = new MessageCodec<String>() {
        @Override
        public String encode(String value) {
            return "{\"text\":\"" + value + "\"}";
        }

        @Override
        public String decode(String json) {
            return json.substring(9, json.length() - 2);
        }
    };
    private static final MessageType<String> PING = MessageType.of("gtest", "ping", 1, TEXT);

    private final GenericContainer<?> redis = new GenericContainer<>("redis:7-alpine")
            .withExposedPorts(6379)
            .withCommand("redis-server", "--user", "default", "off",
                    "--user", "gcore", "on", ">" + REDIS_PASSWORD, "resetchannels", "&gcore:*", "-@all",
                    "+ping", "+select", "+publish", "+subscribe", "+unsubscribe", "+client|setname",
                    "+client|setinfo");
    private final ExecutorService async = Executors.newFixedThreadPool(4);
    private final List<DefaultMessagingService> services = new ArrayList<DefaultMessagingService>();
    private final List<GCoreProblem> problems = new CopyOnWriteArrayList<GCoreProblem>();

    @BeforeAll
    void start() {
        redis.start();
    }

    @AfterAll
    void stop() {
        redis.stop();
        async.shutdownNow();
    }

    @AfterEach
    void closeServices() {
        services.forEach(DefaultMessagingService::close);
        services.clear();
    }

    private DefaultMessagingService service(String id, String password) {
        DefaultMessagingService service = new DefaultMessagingService(DispatchExecutors.of(async, async), async,
                PlayerPresence.NONE, new RedisTransportFactory(), reference -> GCoreResult.success(SecretValue.of(
                        ("${SECRET:redis}".equals(reference) ? password : NETWORK_SECRET).toCharArray())),
                problems::add);
        services.add(service);
        assertTrue(service.activate(MessagingSettings.builder().serverId(id).network("ct")
                .transport(MessagingSettings.Transport.REDIS).secret("${SECRET:network}")
                .redis(new MessagingSettings.Redis(redis.getHost(), redis.getMappedPort(6379), "gcore",
                        "${SECRET:redis}", 0, false))
                .build()));
        return service;
    }

    @Test
    void requestAndBroadcastOverRedisWithAclUser() throws Exception {
        DefaultMessagingService lobby = service("lobby-1", REDIS_PASSWORD);
        DefaultMessagingService arena = service("arena-1", REDIS_PASSWORD);
        await(() -> lobby.status() == MessagingStatus.UP && arena.status() == MessagingStatus.UP);
        MessagingScope arenaScope = arena.openScope("g-arena");
        List<String> seen = new CopyOnWriteArrayList<String>();
        arenaScope.listen(PING, EventDispatch.ASYNC, (context, text) -> seen.add(text));
        arenaScope.respond(PING, PING, EventDispatch.ASYNC,
                (context, text) -> CompletableFuture.completedFuture("pong-" + text));

        MessagingScope lobbyScope = lobby.openScope("g-lobby");
        lobbyScope.send(MessageTarget.broadcast(), PING, "hello").toCompletableFuture().get(5, TimeUnit.SECONDS);
        await(() -> seen.contains("hello"));
        assertEquals("pong-1", lobbyScope.request("arena-1", PING, "1", PING, Duration.ofSeconds(5))
                .toCompletableFuture().get(10, TimeUnit.SECONDS));
        assertTrue(problems.isEmpty(), problems::toString);
    }

    @Test
    void wrongRedisPasswordKeepsTheServiceDown() throws Exception {
        DefaultMessagingService rejected = service("rogue-1", "wrong-password");
        Thread.sleep(1500);
        assertEquals(MessagingStatus.DOWN, rejected.status());
    }

    private static void await(BooleanSupplier condition) throws InterruptedException {
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > until) {
                throw new AssertionError("condition not reached");
            }
            Thread.sleep(20);
        }
    }
}
