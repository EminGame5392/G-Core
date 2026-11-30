// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.messaging.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import xyz.gortex.gmcplugins.core.config.ConfigNode;
import xyz.gortex.gmcplugins.core.config.ConfigValidation;
import xyz.gortex.gmcplugins.core.config.internal.yaml.SafeYamlReader;
import xyz.gortex.gmcplugins.core.config.internal.yaml.YamlSecurityLimits;
import xyz.gortex.gmcplugins.core.result.GCoreResult;

class MessagingSettingsSchemaTest {
    @Test
    void defaultFileDecodesToLoopbackDefaults() {
        MessagingSettings settings = decode(MessagingSettings.DEFAULT_YAML).value().get();
        assertEquals("server", settings.serverId());
        assertEquals("main", settings.network());
        assertEquals(MessagingSettings.Transport.LOOPBACK, settings.transport());
        assertEquals(64 * 1024, settings.maxFrameBytes());
        assertEquals(16, settings.maxDepth());
        assertEquals(Duration.ofSeconds(30), settings.clockWindow());
        assertEquals(Duration.ofSeconds(5), settings.requestTimeout());
        assertEquals(1024, settings.outboundQueue());
        assertEquals(256, settings.subscriptionQueue());
        assertEquals(1024, settings.pendingRequests());
        assertEquals("MessagingSettings{LOOPBACK}", settings.toString());
        assertEquals("Redis{<redacted>}", settings.redis().toString());
        assertEquals("gcore", MessagingSettingsSchema.definition().pluginId());
    }

    @Test
    void decodesRedisNetwork() {
        String yaml = String.join("\n",
                "schema-version: 1",
                "server-id: lobby-1",
                "network: gworld",
                "transport: redis",
                "secret: ${SECRET:network}",
                "previous-secret: ${ENV:OLD_NETWORK}",
                "redis: { host: redis.local, port: 6380, username: gcore, password: '${SECRET:redis}',"
                        + " database: 2, tls: true }",
                "limits: { max-frame-kib: 128, max-depth: 8, clock-window: 10s, request-timeout: 2s }",
                "queues: { outbound: 10, subscription: 20, pending-requests: 30 }",
                "");
        GCoreResult<MessagingSettings> result = decode(yaml);
        assertTrue(result.isSuccess(), () -> result.problem().get().code());
        MessagingSettings settings = result.value().get();
        assertEquals("lobby-1", settings.serverId());
        assertEquals(MessagingSettings.Transport.REDIS, settings.transport());
        assertEquals("${ENV:OLD_NETWORK}", settings.previousSecretReference());
        assertEquals("redis.local", settings.redis().host());
        assertEquals(6380, settings.redis().port());
        assertEquals("gcore", settings.redis().username());
        assertEquals("${SECRET:redis}", settings.redis().passwordReference());
        assertEquals(2, settings.redis().database());
        assertTrue(settings.redis().tls());
        assertEquals(128 * 1024, settings.maxFrameBytes());
        assertEquals(30, settings.pendingRequests());
    }

    @Test
    void validationRejectsUnsafeValues() {
        assertEquals("MSG_CONFIG_SERVER_ID", code(MessagingSettings.builder().serverId("Lobby")));
        assertEquals("MSG_CONFIG_NETWORK", code(MessagingSettings.builder().network("")));
        assertEquals("MSG_CONFIG_SECRET_REFERENCE", code(MessagingSettings.builder().secret("plain")));
        assertEquals("MSG_CONFIG_SECRET_REFERENCE", code(MessagingSettings.builder().previousSecret("x")));
        assertEquals("MSG_CONFIG_DURATION", code(MessagingSettings.builder().clockWindow(Duration.ofSeconds(1))));
        assertEquals("MSG_CONFIG_DURATION", code(MessagingSettings.builder().clockWindow(Duration.ofMinutes(3))));
        assertEquals("MSG_CONFIG_DURATION", code(MessagingSettings.builder().requestTimeout(Duration.ZERO)));
        assertEquals("MSG_CONFIG_DURATION", code(MessagingSettings.builder().requestTimeout(Duration.ofMinutes(2))));
        MessagingSettings.Builder redis = MessagingSettings.builder().transport(MessagingSettings.Transport.REDIS);
        assertEquals("MSG_CONFIG_SECRET_REQUIRED", code(redis));
        redis.secret("${SECRET:network}");
        assertTrue(MessagingSettingsSchema.validate(redis.build()).isValid());
        assertEquals("MSG_CONFIG_HOST", code(redis.redis(new MessagingSettings.Redis("bad host", 1, "", "", 0, false))));
        assertEquals("MSG_CONFIG_USERNAME", code(redis.redis(new MessagingSettings.Redis("h", 1, "a b", "", 0, false))));
        assertEquals("MSG_CONFIG_SECRET_REFERENCE",
                code(redis.redis(new MessagingSettings.Redis("h", 1, "", "pw", 0, false))));
        assertFalse(decode("schema-version: 1\ntransport: carrier-pigeon\n").isSuccess());
    }

    private static String code(MessagingSettings.Builder builder) {
        ConfigValidation validation = MessagingSettingsSchema.validate(builder.build());
        assertFalse(validation.isValid());
        return validation.problems().get(0).code();
    }

    private static GCoreResult<MessagingSettings> decode(String yaml) {
        ConfigNode node = new SafeYamlReader().read(yaml.getBytes(StandardCharsets.UTF_8),
                YamlSecurityLimits.defaults()).value().get();
        Map<String, ConfigNode> values = new LinkedHashMap<String, ConfigNode>(node.mapping());
        values.remove("schema-version");
        return MessagingSettingsSchema.schema().decode(xyz.gortex.gmcplugins.core.config.ConfigNodes.mapping(values));
    }
}
