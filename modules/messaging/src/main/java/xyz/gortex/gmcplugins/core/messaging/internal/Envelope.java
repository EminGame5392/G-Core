// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.messaging.internal;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;
import xyz.gortex.gmcplugins.core.messaging.MessageTarget;

/** Body of a frame, format version 1. */
final class Envelope {
    static final int VERSION = 1;
    static final Pattern TYPE = Pattern.compile(
            "[a-z][a-z0-9_-]{0,31}:[a-z][a-z0-9_.-]{0,63}@[1-9][0-9]{0,2}");
    private static final Pattern SERVER = Pattern.compile(MessageTarget.SERVER_ID_PATTERN);
    private static final Pattern UUID_TEXT = Pattern.compile(
            "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");
    private static final String PLAYER = "player:";
    private static final java.util.Set<String> FIELDS = new java.util.HashSet<String>(java.util.Arrays.asList(
            "v", "id", "corr", "kind", "net", "src", "dst", "type", "ts", "ttl", "payload"));

    enum Kind {
        EVENT("event"), REQUEST("request"), RESPONSE("response"), ERROR("error");

        private final String wire;

        Kind(String wire) {
            this.wire = wire;
        }

        static Kind parse(String value) {
            for (Kind kind : values()) {
                if (kind.wire.equals(value)) {
                    return kind;
                }
            }
            throw new IllegalArgumentException("unknown kind");
        }
    }

    final UUID id;
    final UUID correlation;
    final Kind kind;
    final String network;
    final String source;
    final MessageTarget target;
    final String type;
    final long timestamp;
    final long ttl;
    final JsonObject payload;

    Envelope(UUID id, UUID correlation, Kind kind, String network, String source,
            MessageTarget target, String type, long timestamp, long ttl, JsonObject payload) {
        this.id = Objects.requireNonNull(id, "id");
        this.correlation = correlation;
        this.kind = Objects.requireNonNull(kind, "kind");
        this.network = Objects.requireNonNull(network, "network");
        this.source = Objects.requireNonNull(source, "source");
        this.target = Objects.requireNonNull(target, "target");
        this.type = Objects.requireNonNull(type, "type");
        this.timestamp = timestamp;
        this.ttl = ttl;
        this.payload = Objects.requireNonNull(payload, "payload");
    }

    byte[] toBytes() {
        JsonObject body = new JsonObject();
        body.addProperty("v", VERSION);
        body.addProperty("id", id.toString());
        if (correlation != null) {
            body.addProperty("corr", correlation.toString());
        }
        body.addProperty("kind", kind.wire);
        body.addProperty("net", network);
        body.addProperty("src", source);
        body.addProperty("dst", wireTarget(target));
        body.addProperty("type", type);
        body.addProperty("ts", timestamp);
        body.addProperty("ttl", ttl);
        body.add("payload", payload);
        return body.toString().getBytes(StandardCharsets.UTF_8);
    }

    /**
     * Parses and validates a verified body.
     *
     * @param body UTF-8 JSON
     * @param maxPayloadDepth payload nesting limit
     * @return envelope
     * @throws IllegalArgumentException for any format violation
     */
    static Envelope parse(byte[] body, int maxPayloadDepth) {
        JsonObject json = BoundedJson.parseObject(new String(body, StandardCharsets.UTF_8),
                maxPayloadDepth + 1);
        for (String name : json.keySet()) {
            if (!FIELDS.contains(name)) {
                throw new IllegalArgumentException("unknown field");
            }
        }
        if (integer(json, "v") != VERSION) {
            throw new IllegalArgumentException("unsupported version");
        }
        UUID id = uuid(text(json, "id"));
        UUID correlation = json.has("corr") ? uuid(text(json, "corr")) : null;
        Kind kind = Kind.parse(text(json, "kind"));
        String network = server(text(json, "net"));
        String source = server(text(json, "src"));
        MessageTarget target = parseTarget(text(json, "dst"));
        String type = text(json, "type");
        if (!TYPE.matcher(type).matches()) {
            throw new IllegalArgumentException("invalid type");
        }
        long timestamp = integer(json, "ts");
        long ttl = integer(json, "ttl");
        JsonElement payload = json.get("payload");
        if (payload == null || !payload.isJsonObject()) {
            throw new IllegalArgumentException("payload must be an object");
        }
        if ((kind == Kind.RESPONSE || kind == Kind.ERROR) != (correlation != null)) {
            throw new IllegalArgumentException("correlation mismatch");
        }
        return new Envelope(id, correlation, kind, network, source, target, type, timestamp, ttl,
                payload.getAsJsonObject());
    }

    static String wireTarget(MessageTarget target) {
        switch (target.kind()) {
            case BROADCAST:
                return "*";
            case SERVER:
                return target.serverId().get();
            default:
                return PLAYER + target.playerId().get();
        }
    }

    static MessageTarget parseTarget(String value) {
        if ("*".equals(value)) {
            return MessageTarget.broadcast();
        }
        if (value.startsWith(PLAYER)) {
            return MessageTarget.player(uuid(value.substring(PLAYER.length())));
        }
        return MessageTarget.server(server(value));
    }

    private static String text(JsonObject json, String name) {
        JsonElement value = json.get(name);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) {
            throw new IllegalArgumentException(name + " must be a string");
        }
        return value.getAsString();
    }

    private static long integer(JsonObject json, String name) {
        JsonElement value = json.get(name);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) {
            throw new IllegalArgumentException(name + " must be a number");
        }
        JsonPrimitive primitive = value.getAsJsonPrimitive();
        try {
            return primitive.getAsBigDecimal().longValueExact();
        } catch (ArithmeticException notLong) {
            throw new IllegalArgumentException(name + " must be a long", notLong);
        }
    }

    private static UUID uuid(String value) {
        if (!UUID_TEXT.matcher(value).matches()) {
            throw new IllegalArgumentException("invalid UUID");
        }
        return UUID.fromString(value);
    }

    private static String server(String value) {
        if (!SERVER.matcher(value).matches()) {
            throw new IllegalArgumentException("invalid server id");
        }
        return value;
    }
}
