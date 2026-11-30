// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.messaging.internal;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.google.gson.Strictness;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import java.io.IOException;
import java.io.StringReader;
import java.math.BigDecimal;

/** Strict JSON parser with a nesting limit; no reflection, no duplicate keys, no trailing data. */
final class BoundedJson {
    private BoundedJson() {
        throw new AssertionError("No instances");
    }

    /**
     * Parses one JSON object.
     *
     * @param text untrusted text
     * @param maxDepth deepest allowed nesting, the top object counts as 1
     * @return parsed object
     * @throws IllegalArgumentException for malformed text, other top-level values, duplicate
     *     keys or too deep nesting
     */
    static JsonObject parseObject(String text, int maxDepth) {
        try (JsonReader reader = new JsonReader(new StringReader(text))) {
            reader.setStrictness(Strictness.STRICT);
            if (reader.peek() != JsonToken.BEGIN_OBJECT) {
                throw new IllegalArgumentException("JSON object expected");
            }
            JsonElement value = read(reader, 1, maxDepth);
            if (reader.peek() != JsonToken.END_DOCUMENT) {
                throw new IllegalArgumentException("trailing data");
            }
            return value.getAsJsonObject();
        } catch (IOException | IllegalStateException | NumberFormatException failure) {
            throw new IllegalArgumentException("malformed JSON", failure);
        }
    }

    private static JsonElement read(JsonReader reader, int depth, int maxDepth) throws IOException {
        JsonToken token = reader.peek();
        switch (token) {
            case BEGIN_OBJECT: {
                requireDepth(depth, maxDepth);
                JsonObject object = new JsonObject();
                reader.beginObject();
                while (reader.hasNext()) {
                    String name = reader.nextName();
                    if (object.has(name)) {
                        throw new IllegalArgumentException("duplicate key");
                    }
                    object.add(name, read(reader, depth + 1, maxDepth));
                }
                reader.endObject();
                return object;
            }
            case BEGIN_ARRAY: {
                requireDepth(depth, maxDepth);
                JsonArray array = new JsonArray();
                reader.beginArray();
                while (reader.hasNext()) {
                    array.add(read(reader, depth + 1, maxDepth));
                }
                reader.endArray();
                return array;
            }
            case STRING:
                return new JsonPrimitive(reader.nextString());
            case NUMBER:
                return new JsonPrimitive(new BigDecimal(reader.nextString()));
            case BOOLEAN:
                return new JsonPrimitive(reader.nextBoolean());
            case NULL:
                reader.nextNull();
                return JsonNull.INSTANCE;
            default:
                throw new IllegalArgumentException("unexpected " + token);
        }
    }

    private static void requireDepth(int depth, int maxDepth) {
        if (depth > maxDepth) {
            throw new IllegalArgumentException("JSON is nested too deeply");
        }
    }
}
