// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.messaging.internal;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import xyz.gortex.gmcplugins.core.messaging.MessageTarget;

class ProtocolPrimitivesTest {
    static final char[] KEY = "0123456789abcdef0123456789abcdef".toCharArray();
    static final char[] OLD_KEY = "fedcba9876543210fedcba9876543210".toCharArray();

    @Test
    void framesVerifyOnlyWithTheSigningKey() {
        FrameCodec signer = FrameCodec.of(KEY, null);
        byte[] body = "{\"a\":1}".getBytes(StandardCharsets.UTF_8);
        String frame = signer.encode(body);
        assertTrue(frame.startsWith("GCM1."));
        assertEquals(signer.keyId(), frame.split("\\.")[2]);
        assertArrayEquals(body, signer.decode(frame).get());

        FrameCodec stranger = FrameCodec.of(OLD_KEY, null);
        assertFalse(stranger.decode(frame).isPresent());
        String[] parts = frame.split("\\.");
        String tamperedBody = "GCM1." + parts[1].substring(0, parts[1].length() - 1)
                + (parts[1].endsWith("A") ? "B" : "A") + '.' + parts[2] + '.' + parts[3];
        assertFalse(signer.decode(tamperedBody).isPresent());
        assertFalse(signer.decode(frame + ".x").isPresent());
        assertFalse(signer.decode("GCM2" + frame.substring(4)).isPresent());
        assertFalse(signer.decode("GCM1.abc").isPresent());
        assertFalse(signer.decode("GCM1.a+c." + parts[2] + '.' + parts[3]).isPresent());
        assertFalse(signer.decode("GCM1." + parts[1] + ".XYZ." + parts[3]).isPresent());
        assertFalse(signer.decode("GCM1." + parts[1] + '.' + parts[2] + ".A").isPresent());
        assertFalse(signer.decode("nodots").isPresent());
    }

    @Test
    void previousKeyIsAcceptedDuringRotation() {
        String oldFrame = FrameCodec.of(OLD_KEY, null).encode(new byte[] {'{', '}'});
        FrameCodec rotated = FrameCodec.of(KEY, OLD_KEY);
        assertTrue(rotated.decode(oldFrame).isPresent());
        assertNotEquals(FrameCodec.of(OLD_KEY, null).keyId(), rotated.keyId());
        assertFalse(FrameCodec.of(KEY, null).decode(oldFrame).isPresent());
        assertEquals(32, FrameCodec.utf8Length(KEY));
        assertEquals(4, FrameCodec.utf8Length("ёё".toCharArray()));
        assertThrows(IllegalStateException.class, () -> FrameCodec.of(new char[0], null));
    }

    @Test
    void boundedJsonRejectsDepthDuplicatesAndTrailingData() {
        assertEquals(1, BoundedJson.parseObject("{\"a\":[1,{\"b\":null}],\"c\":true,\"d\":\"x\"}", 3)
                .get("a").getAsJsonArray().get(0).getAsInt());
        assertThrows(IllegalArgumentException.class, () -> BoundedJson.parseObject("{\"a\":[[1]]}", 2));
        assertThrows(IllegalArgumentException.class, () -> BoundedJson.parseObject("{\"a\":1,\"a\":2}", 4));
        assertThrows(IllegalArgumentException.class, () -> BoundedJson.parseObject("{} {}", 4));
        assertThrows(IllegalArgumentException.class, () -> BoundedJson.parseObject("[1]", 4));
        assertThrows(IllegalArgumentException.class, () -> BoundedJson.parseObject("{a:1}", 4));
        assertThrows(IllegalArgumentException.class, () -> BoundedJson.parseObject("{\"a\":", 4));
        assertThrows(IllegalArgumentException.class, () -> BoundedJson.parseObject("", 4));
    }

    @Test
    void envelopeRoundTripsAndRejectsMalformedBodies() {
        UUID id = UUID.randomUUID();
        UUID player = UUID.randomUUID();
        JsonObject payload = new JsonObject();
        payload.addProperty("arena", "a1");
        Envelope event = new Envelope(id, null, Envelope.Kind.EVENT, "main", "lobby-1",
                MessageTarget.player(player), "gevents:raid@1", 10L, 30_000L, payload);
        Envelope parsed = Envelope.parse(event.toBytes(), 4);
        assertEquals(id, parsed.id);
        assertEquals(MessageTarget.player(player), parsed.target);
        assertEquals("a1", parsed.payload.get("arena").getAsString());
        Envelope response = new Envelope(UUID.randomUUID(), id, Envelope.Kind.RESPONSE, "main", "s2",
                MessageTarget.broadcast(), "gevents:raid@1", 10L, 5L, payload);
        assertEquals(id, Envelope.parse(response.toBytes(), 4).correlation);
        assertEquals(MessageTarget.server("s2"), Envelope.parseTarget("s2"));

        String good = new String(event.toBytes(), StandardCharsets.UTF_8);
        String[] broken = {
            good.replace("\"v\":1", "\"v\":2"),
            good.replace("\"kind\":\"event\"", "\"kind\":\"other\""),
            good.replace("\"kind\":\"event\"", "\"kind\":\"response\""),
            good.replace("\"src\":\"lobby-1\"", "\"src\":\"Lobby\""),
            good.replace("\"type\":\"gevents:raid@1\"", "\"type\":\"gevents:raid@0\""),
            good.replace("\"ts\":10", "\"ts\":1.5"),
            good.replace("\"ts\":10", "\"ts\":\"10\""),
            good.replace("\"ts\":10", "\"ts\":1e40"),
            good.replace("\"id\":\"" + id, "\"id\":\"" + id.toString().toUpperCase()),
            good.replace("\"net\":\"main\"", "\"net\":5"),
            good.replace("{\"arena\":\"a1\"}", "[1]"),
            good.replace("\"v\":1", "\"v\":1,\"extra\":1"),
            good.replace("\"dst\":\"player:" + player, "\"dst\":\"player:x"),
            good.replace(",\"payload\":{\"arena\":\"a1\"}", ""),
        };
        for (String body : broken) {
            assertThrows(IllegalArgumentException.class,
                    () -> Envelope.parse(body.getBytes(StandardCharsets.UTF_8), 4), body);
        }
    }

    @Test
    void replayCacheRejectsDuplicatesAndFailsClosedWhenFull() {
        long[] now = {0};
        ReplayCache cache = new ReplayCache(2, 100, () -> now[0]);
        UUID first = UUID.randomUUID();
        assertEquals(ReplayCache.Result.ACCEPTED, cache.add(first));
        assertEquals(ReplayCache.Result.DUPLICATE, cache.add(first));
        assertEquals(ReplayCache.Result.ACCEPTED, cache.add(UUID.randomUUID()));
        assertEquals(ReplayCache.Result.FULL, cache.add(UUID.randomUUID()));
        now[0] = 100;
        assertEquals(ReplayCache.Result.ACCEPTED, cache.add(UUID.randomUUID()));
        assertEquals(1, cache.size());
        assertThrows(IllegalArgumentException.class, () -> new ReplayCache(0, 1, () -> 0));
    }

    @Test
    void rateLimiterRefillsAndBoundsSources() {
        long[] now = {0};
        SourceRateLimiter limiter = new SourceRateLimiter(1000, 2, 1, () -> now[0]);
        assertTrue(limiter.tryAcquire("a"));
        assertTrue(limiter.tryAcquire("a"));
        assertFalse(limiter.tryAcquire("a"));
        now[0] = 1;
        assertTrue(limiter.tryAcquire("a"));
        assertFalse(limiter.tryAcquire("b"));
        assertTrue(SourceRateLimiter.standard(() -> 0).tryAcquire("x"));
    }
}
