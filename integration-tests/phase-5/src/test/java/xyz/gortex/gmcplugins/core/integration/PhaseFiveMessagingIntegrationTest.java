// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import xyz.gortex.gmcplugins.core.event.EventDispatch;
import xyz.gortex.gmcplugins.core.event.EventType;
import xyz.gortex.gmcplugins.core.messaging.MessageCodec;
import xyz.gortex.gmcplugins.core.messaging.MessageFormatException;
import xyz.gortex.gmcplugins.core.messaging.MessageTarget;
import xyz.gortex.gmcplugins.core.messaging.MessageType;
import xyz.gortex.gmcplugins.core.messaging.MessagingException;
import xyz.gortex.gmcplugins.core.messaging.MessagingScope;
import xyz.gortex.gmcplugins.core.messaging.MessagingStatus;
import xyz.gortex.gmcplugins.core.messaging.internal.DefaultMessagingService;
import xyz.gortex.gmcplugins.core.messaging.internal.MessagingSettings;

/** Phase 5 vertical slice: two servers exchange typed messages over a shared broker. */
class PhaseFiveMessagingIntegrationTest {
    /** Example payload a future G-* plugin could send. */
    static final class RaidStarted {
        final String arena;
        final int size;

        RaidStarted(String arena, int size) {
            this.arena = arena;
            this.size = size;
        }
    }

    static final MessageCodec<RaidStarted> RAID_CODEC = new MessageCodec<RaidStarted>() {
        @Override
        public String encode(RaidStarted value) {
            JsonObject json = new JsonObject();
            json.addProperty("arena", value.arena);
            json.addProperty("size", value.size);
            return json.toString();
        }

        @Override
        public RaidStarted decode(String json) throws MessageFormatException {
            try {
                JsonObject object = JsonParser.parseString(json).getAsJsonObject();
                return new RaidStarted(object.get("arena").getAsString(), object.get("size").getAsInt());
            } catch (RuntimeException invalid) {
                throw new MessageFormatException("invalid raid");
            }
        }
    };
    static final MessageType<RaidStarted> RAID = MessageType.of("gtest", "raid-started", 1, RAID_CODEC);
    static final MessageType<RaidStarted> QUERY = MessageType.of("gtest", "arena-query", 1, RAID_CODEC);
    static final EventType<String> LOCAL = EventType.of("gtest", "local", String.class);

    private final PhaseFiveHarness.InMemoryBroker broker = new PhaseFiveHarness.InMemoryBroker();
    private final List<PhaseFiveHarness> servers = new ArrayList<PhaseFiveHarness>();

    private PhaseFiveHarness server(String id, String secret) {
        Map<String, String> secrets = new HashMap<String, String>();
        secrets.put("${SECRET:network}", secret);
        PhaseFiveHarness server = new PhaseFiveHarness(broker, MessagingSettings.builder().serverId(id)
                .network("gworld").transport(MessagingSettings.Transport.REDIS).secret("${SECRET:network}")
                .build(), secrets);
        servers.add(server);
        return server;
    }

    @AfterEach
    void stop() throws InterruptedException {
        for (PhaseFiveHarness server : servers) {
            server.close();
        }
        broker.close();
    }

    @Test
    void serversExchangeEventsRequestsAndPlayerMessages() throws Exception {
        String secret = "integration-network-secret-0123456789";
        PhaseFiveHarness lobby = server("lobby-1", secret);
        PhaseFiveHarness arena = server("arena-1", secret);
        await(() -> lobby.messaging().status() == MessagingStatus.UP
                && arena.messaging().status() == MessagingStatus.UP);

        List<String> mainThreadDeliveries = new CopyOnWriteArrayList<String>();
        MessagingScope arenaScope = arena.messaging().openScope("g-arena");
        arenaScope.listen(RAID, EventDispatch.GLOBAL, (context, raid) ->
                mainThreadDeliveries.add(Thread.currentThread().getName() + ':' + raid.arena + ':'
                        + context.sourceServerId()));
        arenaScope.respond(QUERY, QUERY, EventDispatch.ASYNC, (context, query) ->
                CompletableFuture.completedFuture(new RaidStarted(query.arena, 7)));

        MessagingScope lobbyScope = lobby.messaging().openScope("g-lobby");
        List<String> lobbySeen = new CopyOnWriteArrayList<String>();
        lobbyScope.listen(RAID, EventDispatch.ASYNC, (context, raid) -> lobbySeen.add(raid.arena));

        get(lobbyScope.send(MessageTarget.broadcast(), RAID, new RaidStarted("north", 4)));
        await(() -> mainThreadDeliveries.size() == 1 && lobbySeen.size() == 1);
        assertEquals("arena-1-main:north:lobby-1", mainThreadDeliveries.get(0));

        RaidStarted answer = get(lobbyScope.request("arena-1", QUERY, new RaidStarted("south", 0), QUERY,
                Duration.ofSeconds(3)));
        assertEquals("south", answer.arena);
        assertEquals(7, answer.size);

        UUID player = UUID.randomUUID();
        arena.players.add(player);
        get(lobbyScope.send(MessageTarget.player(player), RAID, new RaidStarted("player", 1)));
        await(() -> mainThreadDeliveries.size() == 2);
        assertEquals(1, lobbySeen.size());

        List<String> local = new CopyOnWriteArrayList<String>();
        lobby.events().openScope("g-lobby").subscribe(LOCAL, EventDispatch.GLOBAL, local::add);
        assertEquals(1, lobby.events().publish(LOCAL, "only-here").accepted());
        await(() -> local.size() == 1);
        assertTrue(arena.problems.isEmpty(), arena.problems::toString);
        assertTrue(lobby.problems.isEmpty(), lobby.problems::toString);
    }

    @Test
    void foreignSecretIsRejectedAndStoppedServerTimesOut() throws Exception {
        PhaseFiveHarness lobby = server("lobby-1", "integration-network-secret-0123456789");
        PhaseFiveHarness intruder = server("rogue-1", "another-secret-that-is-long-enough-xx");
        await(() -> intruder.messaging().status() == MessagingStatus.UP);
        List<String> seen = new CopyOnWriteArrayList<String>();
        lobby.messaging().openScope("g-lobby").listen(RAID, EventDispatch.ASYNC, (context, raid) -> seen.add(raid.arena));
        get(intruder.messaging().openScope("g-rogue").send(MessageTarget.broadcast(), RAID, new RaidStarted("x", 1)));
        await(() -> !lobby.problems.isEmpty());
        assertEquals(DefaultMessagingService.FRAME_REJECTED, lobby.problems.get(0).code());
        assertEquals("signature", lobby.problems.get(0).context().get("reason"));
        assertTrue(seen.isEmpty());

        PhaseFiveHarness arena = server("arena-1", "integration-network-secret-0123456789");
        await(() -> arena.messaging().status() == MessagingStatus.UP);
        arena.close();
        servers.remove(arena);
        assertEquals(MessagingException.TIMEOUT, failure(lobby.messaging().openScope("g-lobby2").request(
                "arena-1", QUERY, new RaidStarted("q", 0), QUERY, Duration.ofMillis(200))));
        assertFalse(lobby.problems.isEmpty());
        assertEquals(Collections.emptyList(), seen);
    }

    private static void await(BooleanSupplier condition) throws InterruptedException {
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > until) {
                throw new AssertionError("condition not reached");
            }
            Thread.sleep(5);
        }
    }

    private static <T> T get(CompletionStage<T> stage) throws Exception {
        return stage.toCompletableFuture().get(5, TimeUnit.SECONDS);
    }

    private static String failure(CompletionStage<?> stage) {
        try {
            stage.toCompletableFuture().get(5, TimeUnit.SECONDS);
        } catch (ExecutionException failure) {
            return ((MessagingException) failure.getCause()).code();
        } catch (Exception other) {
            throw new AssertionError(other);
        }
        throw new AssertionError("stage succeeded");
    }
}
