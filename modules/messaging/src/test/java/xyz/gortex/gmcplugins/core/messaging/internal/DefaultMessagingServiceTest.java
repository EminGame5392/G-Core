// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.messaging.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import xyz.gortex.gmcplugins.core.config.SecretValue;
import xyz.gortex.gmcplugins.core.event.EventDispatch;
import xyz.gortex.gmcplugins.core.event.Subscription;
import xyz.gortex.gmcplugins.core.event.internal.DispatchExecutors;
import xyz.gortex.gmcplugins.core.messaging.MessageCodec;
import xyz.gortex.gmcplugins.core.messaging.MessageContext;
import xyz.gortex.gmcplugins.core.messaging.MessageFormatException;
import xyz.gortex.gmcplugins.core.messaging.MessageTarget;
import xyz.gortex.gmcplugins.core.messaging.MessageType;
import xyz.gortex.gmcplugins.core.messaging.MessagingException;
import xyz.gortex.gmcplugins.core.messaging.MessagingScope;
import xyz.gortex.gmcplugins.core.messaging.MessagingStatus;
import xyz.gortex.gmcplugins.core.result.GCoreProblem;
import xyz.gortex.gmcplugins.core.result.GCoreResult;

class DefaultMessagingServiceTest {
    static final MessageCodec<String> TEXT = new MessageCodec<String>() {
        @Override
        public String encode(String value) throws MessageFormatException {
            if (value.startsWith("!")) {
                throw new MessageFormatException("bad");
            }
            JsonObject json = new JsonObject();
            json.addProperty("text", value);
            return json.toString();
        }

        @Override
        public String decode(String json) throws MessageFormatException {
            JsonObject object = JsonParser.parseString(json).getAsJsonObject();
            if (!object.has("text")) {
                throw new MessageFormatException("no text");
            }
            return object.get("text").getAsString();
        }
    };
    static final MessageType<String> RAID = MessageType.of("gevents", "raid", 1, TEXT);
    static final MessageType<String> ASK = MessageType.of("gevents", "ask", 1, TEXT);
    static final MessageType<String> ANSWER = MessageType.of("gevents", "answer", 1, TEXT);

    private final FakeNetwork network = new FakeNetwork();
    private final long[] now = {1_000_000L};
    private final List<Node> nodes = new ArrayList<Node>();

    final class Node {
        final List<GCoreProblem> problems = new CopyOnWriteArrayList<GCoreProblem>();
        final Set<UUID> players = Collections.newSetFromMap(new ConcurrentHashMap<UUID, Boolean>());
        final List<FakeNetwork.Transport> transports = new ArrayList<FakeNetwork.Transport>();
        final DefaultMessagingService service;
        final MessagingScope scope;

        Node(Map<String, String> secrets, java.util.concurrent.Executor async) {
            service = new DefaultMessagingService(DispatchExecutors.of(async, async), async,
                    players::contains, (settings, password) -> {
                        FakeNetwork.Transport transport = network.transport();
                        transports.add(transport);
                        return transport;
                    }, reference -> secrets.containsKey(reference)
                            ? GCoreResult.success(SecretValue.of(secrets.get(reference).toCharArray()))
                            : GCoreResult.<SecretValue>failure(GCoreProblem.of("CONFIG_SECRET_MISSING", "x")),
                    problems::add, () -> now[0]);
            scope = service.openScope("gtest");
            nodes.add(this);
        }

        List<String> reasons() {
            List<String> reasons = new ArrayList<String>();
            for (GCoreProblem problem : problems) {
                reasons.add(problem.code() + ":" + problem.context().get("reason"));
            }
            return reasons;
        }
    }

    private static Map<String, String> secrets() {
        Map<String, String> secrets = new HashMap<String, String>();
        secrets.put("${SECRET:network}", new String(ProtocolPrimitivesTest.KEY));
        secrets.put("${SECRET:old}", new String(ProtocolPrimitivesTest.OLD_KEY));
        secrets.put("${SECRET:short}", "short");
        secrets.put("${SECRET:redis}", "pw");
        return secrets;
    }

    private Node redisNode(String serverId) {
        return redisNode(serverId, MessagingSettings.builder().secret("${SECRET:network}"));
    }

    private Node redisNode(String serverId, MessagingSettings.Builder settings) {
        Node node = new Node(secrets(), Runnable::run);
        assertTrue(node.service.activate(settings.serverId(serverId)
                .transport(MessagingSettings.Transport.REDIS).build()));
        return node;
    }

    @AfterEach
    void closeNodes() {
        for (Node node : nodes) {
            node.service.close();
        }
    }

    @Test
    void requestGetsResponseAndBroadcastReachesEveryServerOnce() throws Exception {
        Node lobby = redisNode("lobby-1");
        Node arena = redisNode("arena-1");
        List<String> lobbySeen = new ArrayList<String>();
        List<String> arenaSeen = new ArrayList<String>();
        List<MessageContext> contexts = new ArrayList<MessageContext>();
        lobby.scope.listen(RAID, EventDispatch.ASYNC, (context, text) -> lobbySeen.add(text));
        arena.scope.listen(RAID, EventDispatch.GLOBAL, (context, text) -> {
            contexts.add(context);
            arenaSeen.add(text);
        });
        arena.scope.respond(ASK, ANSWER, EventDispatch.ASYNC,
                (context, question) -> CompletableFuture.completedFuture("pong:" + question));

        assertEquals("pong:ping", get(lobby.scope.request("arena-1", ASK, "ping", ANSWER, Duration.ofSeconds(2))));
        get(lobby.scope.send(MessageTarget.broadcast(), RAID, "started"));
        assertEquals(Collections.singletonList("started"), lobbySeen);
        assertEquals(Collections.singletonList("started"), arenaSeen);
        assertEquals("lobby-1", contexts.get(0).sourceServerId());
        assertEquals(now[0], contexts.get(0).sentAtMillis());

        get(lobby.scope.send(MessageTarget.server("arena-1"), RAID, "direct"));
        get(lobby.scope.send(MessageTarget.server("lobby-1"), RAID, "self"));
        assertEquals(java.util.Arrays.asList("started", "self"), lobbySeen);
        assertEquals(java.util.Arrays.asList("started", "direct"), arenaSeen);
        assertEquals("pong:me", get(arena.scope.request("arena-1", ASK, "me", ANSWER, null)));
        assertEquals(Optional.of("lobby-1"), lobby.service.serverId());
        assertEquals(MessagingStatus.UP, lobby.service.status());
        assertTrue(lobby.problems.isEmpty(), lobby.reasons()::toString);
        assertTrue(arena.problems.isEmpty(), arena.reasons()::toString);
    }

    @Test
    void forgedReplayedOversizedAndForeignFramesNeverReachHandlers() throws Exception {
        Node lobby = redisNode("lobby-1");
        Node arena = redisNode("arena-1", MessagingSettings.builder().secret("${SECRET:network}").maxFrameKib(1));
        AtomicInteger handled = new AtomicInteger();
        arena.scope.listen(RAID, EventDispatch.ASYNC, (context, text) -> handled.incrementAndGet());
        get(lobby.scope.send(MessageTarget.server("arena-1"), RAID, "x"));
        assertEquals(1, handled.get());
        String frame = network.frames.get(network.frames.size() - 1);
        String channel = "gcore:main:server:arena-1";

        network.inject(channel, frame);
        String[] parts = frame.split("\\.");
        network.inject(channel, parts[0] + '.' + parts[1] + '.' + parts[2] + '.' + "AAAA" + parts[3].substring(4));
        StringBuilder huge = new StringBuilder();
        for (int index = 0; index < 1100; index++) {
            huge.append('x');
        }
        network.inject(channel, huge.toString());
        FrameCodec signer = FrameCodec.of(ProtocolPrimitivesTest.KEY, null);
        network.inject(channel, signer.encode("{\"v\":1}".getBytes(StandardCharsets.UTF_8)));
        network.inject(channel, signer.encode(body(frame, "\"net\":\"main\"", "\"net\":\"other\"")));
        network.inject(channel, signer.encode(body(frame, "\"ts\":" + now[0], "\"ts\":" + (now[0] - 31_000))));
        network.inject(channel, signer.encode(body(frame, "\"dst\":\"arena-1\"", "\"dst\":\"hub-1\"")));
        network.inject(channel, signer.encode(body(frame, "\"type\":\"gevents:raid@1\"", "\"type\":\"gevents:unknown@1\"")));
        network.inject(channel, signer.encode(body(frame, "{\"text\":\"x\"}", "{\"other\":1}")));
        network.inject(channel, FrameCodec.of(ProtocolPrimitivesTest.OLD_KEY, null).encode(body(frame, "a", "a")));

        assertEquals(1, handled.get());
        List<String> reasons = arena.reasons();
        for (String reason : new String[] {"replay", "signature", "size", "format", "network", "clock",
                "target", "type", "codec"}) {
            assertTrue(reasons.contains("MSG_FRAME_REJECTED:" + reason), reason + " in " + reasons);
        }
    }

    @Test
    void unknownBroadcastTypesAreIgnoredButUnknownDirectTypesAreReported() throws Exception {
        Node lobby = redisNode("lobby-1");
        Node arena = redisNode("arena-1");
        get(lobby.scope.send(MessageTarget.broadcast(), RAID, "nobody listens"));
        get(lobby.scope.send(MessageTarget.player(UUID.randomUUID()), RAID, "nobody here"));
        assertTrue(arena.problems.isEmpty(), arena.reasons()::toString);
        get(lobby.scope.send(MessageTarget.server("arena-1"), RAID, "direct"));
        assertEquals(Collections.singletonList("MSG_FRAME_REJECTED:type"), arena.reasons());
    }

    @Test
    void rateLimitAndReplayCapacityFailClosed() throws Exception {
        Node lobby = redisNode("lobby-1");
        Node arena = redisNode("arena-1");
        AtomicInteger handled = new AtomicInteger();
        arena.scope.listen(RAID, EventDispatch.ASYNC, (context, text) -> handled.incrementAndGet());
        for (int index = 0; index < SourceRateLimiter.BURST + 5; index++) {
            lobby.scope.send(MessageTarget.server("arena-1"), RAID, "x");
        }
        assertEquals(SourceRateLimiter.BURST, handled.get());
        assertTrue(arena.reasons().contains("MSG_FRAME_REJECTED:rate"));
    }

    @Test
    void previousKeyAcceptedDuringRotation() throws Exception {
        Node lobby = redisNode("lobby-1", MessagingSettings.builder().secret("${SECRET:old}"));
        Node arena = redisNode("arena-1", MessagingSettings.builder().secret("${SECRET:network}")
                .previousSecret("${SECRET:old}"));
        List<String> seen = new ArrayList<String>();
        arena.scope.listen(RAID, EventDispatch.ASYNC, (context, text) -> seen.add(text));
        get(lobby.scope.send(MessageTarget.broadcast(), RAID, "old-key"));
        assertEquals(Collections.singletonList("old-key"), seen);
    }

    @Test
    void remoteErrorsReachTheRequester() throws Exception {
        Node lobby = redisNode("lobby-1");
        Node arena = redisNode("arena-1", MessagingSettings.builder().secret("${SECRET:network}").subscriptionQueue(1));
        assertEquals(MessagingException.NO_RESPONDER,
                failure(lobby.scope.request("arena-1", ASK, "q", ANSWER, Duration.ofSeconds(2))));

        Subscription failing = arena.scope.respond(ASK, ANSWER, EventDispatch.ASYNC, (context, question) -> {
            throw new IllegalStateException("boom");
        });
        assertThrows(IllegalStateException.class, () -> arena.scope.respond(ASK, ANSWER, EventDispatch.ASYNC,
                (context, question) -> CompletableFuture.completedFuture("x")));
        assertEquals(MessagingException.REMOTE_FAILED,
                failure(lobby.scope.request("arena-1", ASK, "q", ANSWER, Duration.ofSeconds(2))));
        assertEquals(DefaultMessagingService.HANDLER_FAILED, arena.problems.get(0).code());
        failing.cancel();
        failing.close();
        assertFalse(failing.active());

        Subscription nullStage = arena.scope.respond(ASK, ANSWER, EventDispatch.ASYNC, (context, question) -> null);
        assertEquals(MessagingException.REMOTE_FAILED,
                failure(lobby.scope.request("arena-1", ASK, "q", ANSWER, Duration.ofSeconds(2))));
        nullStage.cancel();

        Subscription unencodable = arena.scope.respond(ASK, ANSWER, EventDispatch.ASYNC,
                (context, question) -> CompletableFuture.completedFuture("!unencodable"));
        assertEquals(MessagingException.REMOTE_FAILED,
                failure(lobby.scope.request("arena-1", ASK, "q", ANSWER, Duration.ofSeconds(2))));
        unencodable.cancel();
        arena.scope.respond(ASK, ANSWER, EventDispatch.ASYNC,
                (context, question) -> CompletableFuture.completedFuture("ok"));
        assertEquals(MessagingException.FORMAT,
                failure(lobby.scope.request("arena-1", ASK, "q", RAID, Duration.ofSeconds(2))));
    }

    @Test
    void fullResponderQueueRejectsAndBadRequestPayloadIsAFormatError() throws Exception {
        SerialQueueExecutor manual = new SerialQueueExecutor();
        Node lobby = redisNode("lobby-1");
        Node arena = new Node(secrets(), manual);
        assertTrue(arena.service.activate(MessagingSettings.builder().serverId("arena-1")
                .transport(MessagingSettings.Transport.REDIS).secret("${SECRET:network}")
                .subscriptionQueue(1).build()));
        arena.scope.respond(ASK, ANSWER, EventDispatch.ASYNC,
                (context, question) -> CompletableFuture.completedFuture("a"));
        CompletionStage<String> first = lobby.scope.request("arena-1", ASK, "1", ANSWER, Duration.ofSeconds(2));
        manual.runAll();
        CompletionStage<String> second = lobby.scope.request("arena-1", ASK, "2", ANSWER, Duration.ofSeconds(2));
        CompletionStage<String> third = lobby.scope.request("arena-1", ASK, "3", ANSWER, Duration.ofSeconds(2));
        manual.runInboundOnly();
        assertEquals(MessagingException.REJECTED, failure(third));
        manual.runAll();
        assertEquals("a", get(first));
        assertEquals("a", get(second));

        MessageType<String> strict = MessageType.of("gevents", "ask", 1, new MessageCodec<String>() {
            @Override
            public String encode(String value) {
                return "{\"other\":1}";
            }

            @Override
            public String decode(String json) throws MessageFormatException {
                return TEXT.decode(json);
            }
        });
        CompletionStage<String> bad = lobby.scope.request("arena-1", strict, "x", ANSWER, Duration.ofSeconds(2));
        manual.runAll();
        assertEquals(MessagingException.FORMAT, failure(bad));
    }

    @Test
    void timeoutsQueueLimitsAndClosingFailPendingRequests() throws Exception {
        Node lobby = redisNode("lobby-1", MessagingSettings.builder().secret("${SECRET:network}").pendingRequests(1));
        CompletionStage<String> silent = lobby.scope.request("ghost-1", ASK, "q", ANSWER, Duration.ofMillis(50));
        assertEquals(MessagingException.QUEUE_FULL,
                failure(lobby.scope.request("ghost-1", ASK, "q", ANSWER, Duration.ofSeconds(1))));
        assertEquals(MessagingException.TIMEOUT, failure(silent));

        CompletionStage<String> open = lobby.scope.request("ghost-1", ASK, "q", ANSWER, Duration.ofSeconds(30));
        lobby.scope.close();
        lobby.scope.close();
        assertTrue(lobby.scope.closed());
        assertEquals(MessagingException.CLOSED, failure(open));
        assertEquals(MessagingException.CLOSED,
                failure(lobby.scope.send(MessageTarget.broadcast(), RAID, "x")));
        assertThrows(IllegalStateException.class,
                () -> lobby.scope.listen(RAID, EventDispatch.ASYNC, (context, text) -> { }));
        assertThrows(IllegalStateException.class, () -> lobby.scope.respond(ASK, ANSWER, EventDispatch.ASYNC,
                (context, text) -> null));

        MessagingScope other = lobby.service.openScope("other");
        CompletionStage<String> pendingAtShutdown =
                other.request("ghost-1", ASK, "q", ANSWER, Duration.ofSeconds(30));
        lobby.service.close();
        lobby.service.close();
        assertEquals(MessagingException.CLOSED, failure(pendingAtShutdown));
        assertEquals(MessagingStatus.DOWN, lobby.service.status());
        assertTrue(lobby.transports.get(0).closed);
        assertThrows(IllegalStateException.class, () -> lobby.service.openScope("again"));
        assertFalse(lobby.service.activate(MessagingSettings.defaults()));
    }

    @Test
    void sendFailuresAreExplicit() throws Exception {
        Node lobby = redisNode("lobby-1", MessagingSettings.builder().secret("${SECRET:network}").maxFrameKib(1)
                .maxDepth(2));
        StringBuilder large = new StringBuilder();
        for (int index = 0; index < 2000; index++) {
            large.append('y');
        }
        assertEquals(MessagingException.TOO_LARGE,
                failure(lobby.scope.send(MessageTarget.broadcast(), RAID, large.toString())));
        assertEquals(MessagingException.TOO_LARGE,
                failure(lobby.scope.send(MessageTarget.broadcast(), RAID, large.substring(0, 900))));
        assertEquals(MessagingException.FORMAT,
                failure(lobby.scope.send(MessageTarget.broadcast(), RAID, "!x")));
        MessageType<String> deep = MessageType.of("gevents", "deep", 1, new MessageCodec<String>() {
            @Override
            public String encode(String value) {
                return "{\"a\":{\"b\":{\"c\":1}}}";
            }

            @Override
            public String decode(String json) {
                return json;
            }
        });
        assertEquals(MessagingException.FORMAT, failure(lobby.scope.send(MessageTarget.broadcast(), deep, "x")));
        MessageType<String> nothing = MessageType.of("gevents", "nothing", 1, new MessageCodec<String>() {
            @Override
            public String encode(String value) {
                return null;
            }

            @Override
            public String decode(String json) {
                return json;
            }
        });
        assertEquals(MessagingException.FORMAT, failure(lobby.scope.send(MessageTarget.broadcast(), nothing, "x")));

        network.down = true;
        assertEquals(MessagingStatus.DOWN, lobby.service.status());
        assertEquals(MessagingException.UNAVAILABLE,
                failure(lobby.scope.send(MessageTarget.server("arena-1"), RAID, "x")));
        assertEquals(MessagingException.UNAVAILABLE,
                failure(lobby.scope.request("arena-1", ASK, "x", ANSWER, Duration.ofSeconds(1))));
        assertThrows(IllegalArgumentException.class,
                () -> lobby.scope.request("arena-1", ASK, "x", ANSWER, Duration.ZERO));
        assertThrows(IllegalArgumentException.class,
                () -> lobby.scope.request("arena-1", ASK, "x", ANSWER, Duration.ofMinutes(2)));
    }

    @Test
    void playerTargetsReachOnlyTheServerWithThePlayer() throws Exception {
        Node lobby = redisNode("lobby-1");
        Node arena = redisNode("arena-1");
        Node hub = redisNode("hub-1");
        UUID player = UUID.randomUUID();
        arena.players.add(player);
        Map<String, Integer> seen = new ConcurrentHashMap<String, Integer>();
        for (Node node : new Node[] {lobby, arena, hub}) {
            String id = node.service.serverId().get();
            node.scope.listen(RAID, EventDispatch.ASYNC, (context, text) -> seen.merge(id, 1, Integer::sum));
        }
        get(lobby.scope.send(MessageTarget.player(player), RAID, "hi"));
        assertEquals(Collections.singletonMap("arena-1", 1), seen);
        lobby.players.add(player);
        get(lobby.scope.send(MessageTarget.player(player), RAID, "hi"));
        assertEquals(Integer.valueOf(1), seen.get("lobby-1"));
    }

    @Test
    void loopbackModeKeepsEverythingLocal() throws Exception {
        Node single = new Node(secrets(), Runnable::run);
        assertEquals(MessagingStatus.DOWN, single.service.status());
        assertFalse(single.service.serverId().isPresent());
        assertEquals(MessagingException.UNAVAILABLE,
                failure(single.scope.send(MessageTarget.broadcast(), RAID, "early")));
        List<String> seen = new ArrayList<String>();
        single.scope.listen(RAID, EventDispatch.ASYNC, (context, text) -> {
            seen.add(text);
            if ("boom".equals(text)) {
                throw new IllegalStateException("handler");
            }
        });
        single.scope.respond(ASK, ANSWER, EventDispatch.ASYNC,
                (context, question) -> CompletableFuture.completedFuture(question + "!"));
        assertTrue(single.service.activate(MessagingSettings.defaults()));
        assertFalse(single.service.activate(MessagingSettings.defaults()));
        assertEquals(MessagingStatus.LOCAL_ONLY, single.service.status());
        get(single.scope.send(MessageTarget.broadcast(), RAID, "a"));
        get(single.scope.send(MessageTarget.server("server"), RAID, "b"));
        get(single.scope.send(MessageTarget.broadcast(), RAID, "boom"));
        get(single.scope.send(MessageTarget.player(UUID.randomUUID()), RAID, "nobody"));
        get(single.scope.send(MessageTarget.broadcast(), ANSWER, "no listener"));
        assertEquals(java.util.Arrays.asList("a", "b", "boom"), seen);
        assertEquals(DefaultMessagingService.HANDLER_FAILED, single.problems.get(0).code());
        assertNotNull(single.problems.get(0).correlationId().orElse(null));
        assertEquals("q!", get(single.scope.request("server", ASK, "q", ANSWER, Duration.ofSeconds(1))));
        assertEquals(MessagingException.UNAVAILABLE,
                failure(single.scope.send(MessageTarget.server("other"), RAID, "x")));
        assertEquals(MessagingException.UNAVAILABLE,
                failure(single.scope.request("other", ASK, "q", ANSWER, Duration.ofSeconds(1))));
        assertTrue(single.transports.isEmpty());
        assertThrows(IllegalArgumentException.class, () -> single.service.openScope("Bad"));
    }

    @Test
    void fullListenerQueueIsReported() {
        SerialQueueExecutor manual = new SerialQueueExecutor();
        Node node = new Node(secrets(), manual);
        node.service.activate(MessagingSettings.builder().subscriptionQueue(1).build());
        node.scope.listen(RAID, EventDispatch.ASYNC, (context, text) -> { });
        node.scope.send(MessageTarget.broadcast(), RAID, "1");
        node.scope.send(MessageTarget.broadcast(), RAID, "2");
        assertEquals(DefaultMessagingService.QUEUE_FULL_DIAGNOSTIC, node.problems.get(0).code());
    }

    @Test
    void activationFailuresLeaveTheServiceDown() {
        String[][] cases = {
            {"${SECRET:missing}", "", "", "secret"},
            {"${SECRET:short}", "", "", "secret-length"},
            {"${SECRET:network}", "${SECRET:short}", "", "previous-secret-length"},
            {"${SECRET:network}", "${SECRET:missing}", "", "previous-secret"},
            {"${SECRET:network}", "", "${SECRET:missing}", "redis-password"},
        };
        for (String[] item : cases) {
            Node node = new Node(secrets(), Runnable::run);
            assertFalse(node.service.activate(MessagingSettings.builder()
                    .transport(MessagingSettings.Transport.REDIS).secret(item[0]).previousSecret(item[1])
                    .redis(new MessagingSettings.Redis("h", 1, "", item[2], 0, false)).build()));
            assertEquals(MessagingStatus.DOWN, node.service.status());
            assertEquals("MSG_CONFIG_INVALID:" + item[3], node.reasons().get(0));
        }
        DefaultMessagingService failing = new DefaultMessagingService(DispatchExecutors.of(Runnable::run,
                Runnable::run), Runnable::run, player -> false, TransportFactory.NONE,
                reference -> GCoreResult.success(SecretValue.of(ProtocolPrimitivesTest.KEY)), problem -> { });
        assertFalse(failing.activate(MessagingSettings.builder().transport(MessagingSettings.Transport.REDIS)
                .secret("${SECRET:network}").build()));
        failing.close();

        Node withPassword = new Node(secrets(), Runnable::run);
        assertTrue(withPassword.service.activate(MessagingSettings.builder().serverId("p-1")
                .transport(MessagingSettings.Transport.REDIS).secret("${SECRET:network}")
                .redis(new MessagingSettings.Redis("h", 1, "", "${SECRET:redis}", 0, false)).build()));
    }

    private static byte[] body(byte[] body, String from, String to) {
        return replaceAndRenew(new String(body, StandardCharsets.UTF_8), from, to);
    }

    private static byte[] body(String frame, String from, String to) {
        String body = new String(Base64.getUrlDecoder().decode(frame.split("\\.")[1]), StandardCharsets.UTF_8);
        return replaceAndRenew(body, from, to);
    }

    private static byte[] replaceAndRenew(String body, String from, String to) {
        return body.replace(from, to).replaceFirst("\"id\":\"[0-9a-f-]{36}\"",
                "\"id\":\"" + UUID.randomUUID() + '"').getBytes(StandardCharsets.UTF_8);
    }

    private static <T> T get(CompletionStage<T> stage) throws Exception {
        return stage.toCompletableFuture().get(5, TimeUnit.SECONDS);
    }

    static String failure(CompletionStage<?> stage) {
        ExecutionException failure = assertThrows(ExecutionException.class,
                () -> stage.toCompletableFuture().get(5, TimeUnit.SECONDS));
        assertTrue(failure.getCause() instanceof MessagingException, String.valueOf(failure.getCause()));
        return ((MessagingException) failure.getCause()).code();
    }

    /**
     * Manual executor that separates the inbound frame queue from handler queues: the first task
     * submitted after {@link #runInboundOnly} marks are run, handler drains wait.
     */
    static final class SerialQueueExecutor implements java.util.concurrent.Executor {
        private final java.util.ArrayDeque<Runnable> tasks = new java.util.ArrayDeque<Runnable>();

        @Override
        public synchronized void execute(Runnable command) {
            tasks.add(command);
        }

        void runAll() {
            Runnable next;
            while ((next = poll()) != null) {
                next.run();
            }
        }

        /** Runs tasks submitted so far, but not the ones they submit. */
        void runInboundOnly() {
            int count;
            synchronized (this) {
                count = tasks.size();
            }
            for (int index = 0; index < count; index++) {
                Runnable next = poll();
                if (next != null) {
                    next.run();
                }
            }
        }

        private synchronized Runnable poll() {
            return tasks.poll();
        }
    }
}
