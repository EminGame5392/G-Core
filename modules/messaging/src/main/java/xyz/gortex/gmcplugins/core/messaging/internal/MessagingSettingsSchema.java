// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.messaging.internal;

import java.time.Duration;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;
import xyz.gortex.gmcplugins.core.config.ConfigValidation;
import xyz.gortex.gmcplugins.core.config.ConfigurationDefinition;
import xyz.gortex.gmcplugins.core.config.ConfigurationSchema;
import xyz.gortex.gmcplugins.core.config.Schemas;
import xyz.gortex.gmcplugins.core.messaging.MessageTarget;
import xyz.gortex.gmcplugins.core.result.GCoreProblem;

/** Typed schema v1 of {@code configs/gcore/messaging.yml}. */
public final class MessagingSettingsSchema {
    public static final String PLUGIN_ID = "gcore";
    public static final String NAME = "messaging";
    public static final int VERSION = 1;

    static final Pattern NAME_PATTERN = Pattern.compile(MessageTarget.SERVER_ID_PATTERN);
    static final Pattern SECRET_REFERENCE = Pattern.compile(
            "\\$\\{SECRET:[a-z0-9][a-z0-9._-]{0,127}}|\\$\\{ENV:[A-Za-z_][A-Za-z0-9_]*}");
    private static final Pattern HOST = Pattern.compile(
            "[A-Za-z0-9](?:[A-Za-z0-9.-]{0,251}[A-Za-z0-9])?|\\[[0-9A-Fa-f:.]{2,45}]");
    private static final Pattern USERNAME = Pattern.compile("[A-Za-z0-9_][A-Za-z0-9_.@$-]{0,63}");

    private MessagingSettingsSchema() {
        throw new AssertionError("No instances");
    }

    /**
     * Returns the configuration definition registered by platforms.
     *
     * @return definition of {@code gcore/messaging}
     */
    public static ConfigurationDefinition<MessagingSettings> definition() {
        return ConfigurationDefinition.of(PLUGIN_ID, NAME, VERSION, schema());
    }

    static ConfigurationSchema<MessagingSettings> schema() {
        Map<String, MessagingSettings.Transport> transports =
                new LinkedHashMap<String, MessagingSettings.Transport>();
        transports.put("loopback", MessagingSettings.Transport.LOOPBACK);
        transports.put("redis", MessagingSettings.Transport.REDIS);
        MessagingSettings defaults = MessagingSettings.defaults();
        MessagingSettings.Redis redisDefaults = MessagingSettings.Redis.defaults();

        ConfigurationSchema<MessagingSettings.Redis> redis = Schemas.object(RedisRaw::new)
                .optional("host", Schemas.string(), redisDefaults.host(), (r, v) -> r.host = v)
                .optional("port", Schemas.integer(1, 65_535), redisDefaults.port(), (r, v) -> r.port = v)
                .optional("username", Schemas.string(), "", (r, v) -> r.username = v)
                .optional("password", Schemas.string(), "", (r, v) -> r.password = v)
                .optional("database", Schemas.integer(0, 15), 0, (r, v) -> r.database = v)
                .optional("tls", Schemas.bool(), Boolean.FALSE, (r, v) -> r.tls = v)
                .build(r -> new MessagingSettings.Redis(r.host, r.port, r.username, r.password,
                        r.database, r.tls));
        ConfigurationSchema<Limits> limits = Schemas.object(Limits::new)
                .optional("max-frame-kib", Schemas.integer(1, MessagingSettings.MAX_FRAME_KIB),
                        MessagingSettings.DEFAULT_MAX_FRAME_KIB, (l, v) -> l.maxFrameKib = v)
                .optional("max-depth", Schemas.integer(1, MessagingSettings.MAX_DEPTH),
                        MessagingSettings.DEFAULT_MAX_DEPTH, (l, v) -> l.maxDepth = v)
                .optional("clock-window", Schemas.duration(), MessagingSettings.DEFAULT_CLOCK_WINDOW,
                        (l, v) -> l.clockWindow = v)
                .optional("request-timeout", Schemas.duration(),
                        MessagingSettings.DEFAULT_REQUEST_TIMEOUT, (l, v) -> l.requestTimeout = v)
                .build(l -> l);
        ConfigurationSchema<Queues> queues = Schemas.object(Queues::new)
                .optional("outbound", Schemas.integer(1, MessagingSettings.MAX_QUEUE),
                        MessagingSettings.DEFAULT_QUEUE, (q, v) -> q.outbound = v)
                .optional("subscription", Schemas.integer(1, MessagingSettings.MAX_QUEUE),
                        MessagingSettings.DEFAULT_SUBSCRIPTION_QUEUE, (q, v) -> q.subscription = v)
                .optional("pending-requests", Schemas.integer(1, MessagingSettings.MAX_QUEUE),
                        MessagingSettings.DEFAULT_PENDING_REQUESTS, (q, v) -> q.pending = v)
                .build(q -> q);
        ConfigurationSchema<MessagingSettings> settings = Schemas.object(MessagingSettings.Builder::new)
                .optional("server-id", Schemas.string(), defaults.serverId(),
                        MessagingSettings.Builder::serverId)
                .optional("network", Schemas.string(), defaults.network(), MessagingSettings.Builder::network)
                .optional("transport", Schemas.enumeration(transports), MessagingSettings.Transport.LOOPBACK,
                        MessagingSettings.Builder::transport)
                .optional("secret", Schemas.string(), "", MessagingSettings.Builder::secret)
                .optional("previous-secret", Schemas.string(), "", MessagingSettings.Builder::previousSecret)
                .optional("redis", redis, redisDefaults, MessagingSettings.Builder::redis)
                .optional("limits", limits, new Limits(), (b, l) -> b.maxFrameKib(l.maxFrameKib)
                        .maxDepth(l.maxDepth).clockWindow(l.clockWindow).requestTimeout(l.requestTimeout))
                .optional("queues", queues, new Queues(), (b, q) -> b.outboundQueue(q.outbound)
                        .subscriptionQueue(q.subscription).pendingRequests(q.pending))
                .build(MessagingSettings.Builder::build);
        return Schemas.validated(settings, MessagingSettingsSchema::validate);
    }

    static ConfigValidation validate(MessagingSettings value) {
        if (!NAME_PATTERN.matcher(value.serverId()).matches()) {
            return problem("MSG_CONFIG_SERVER_ID");
        }
        if (!NAME_PATTERN.matcher(value.network()).matches()) {
            return problem("MSG_CONFIG_NETWORK");
        }
        if (!reference(value.secretReference()) || !reference(value.previousSecretReference())) {
            return problem("MSG_CONFIG_SECRET_REFERENCE");
        }
        if (value.clockWindow().compareTo(MessagingSettings.MIN_CLOCK_WINDOW) < 0
                || value.clockWindow().compareTo(MessagingSettings.MAX_CLOCK_WINDOW) > 0
                || value.requestTimeout().isZero()
                || value.requestTimeout().compareTo(MessagingSettings.MAX_REQUEST_TIMEOUT) > 0) {
            return problem("MSG_CONFIG_DURATION");
        }
        if (value.transport() == MessagingSettings.Transport.LOOPBACK) {
            return ConfigValidation.valid();
        }
        if (value.secretReference().isEmpty()) {
            return problem("MSG_CONFIG_SECRET_REQUIRED");
        }
        MessagingSettings.Redis redis = value.redis();
        if (!HOST.matcher(redis.host()).matches()) {
            return problem("MSG_CONFIG_HOST");
        }
        if (!redis.username().isEmpty() && !USERNAME.matcher(redis.username()).matches()) {
            return problem("MSG_CONFIG_USERNAME");
        }
        if (!reference(redis.passwordReference())) {
            return problem("MSG_CONFIG_SECRET_REFERENCE");
        }
        return ConfigValidation.valid();
    }

    private static boolean reference(String value) {
        return value.isEmpty() || SECRET_REFERENCE.matcher(value).matches();
    }

    private static ConfigValidation problem(String code) {
        return ConfigValidation.invalid(Collections.singletonList(
                GCoreProblem.of(code, "gcore.error.config")));
    }

    private static final class RedisRaw {
        private String host;
        private int port;
        private String username;
        private String password;
        private int database;
        private boolean tls;
    }

    private static final class Limits {
        private int maxFrameKib = MessagingSettings.DEFAULT_MAX_FRAME_KIB;
        private int maxDepth = MessagingSettings.DEFAULT_MAX_DEPTH;
        private Duration clockWindow = MessagingSettings.DEFAULT_CLOCK_WINDOW;
        private Duration requestTimeout = MessagingSettings.DEFAULT_REQUEST_TIMEOUT;
    }

    private static final class Queues {
        private int outbound = MessagingSettings.DEFAULT_QUEUE;
        private int subscription = MessagingSettings.DEFAULT_SUBSCRIPTION_QUEUE;
        private int pending = MessagingSettings.DEFAULT_PENDING_REQUESTS;
    }
}
