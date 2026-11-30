// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.messaging.internal;

import java.time.Duration;
import java.util.Objects;

/** Validated content of {@code configs/gcore/messaging.yml}; secrets are references only. */
public final class MessagingSettings {
    /** Transport kind. */
    public enum Transport { LOOPBACK, REDIS }

    public static final int DEFAULT_MAX_FRAME_KIB = 64;
    public static final int MAX_FRAME_KIB = 1024;
    public static final int DEFAULT_MAX_DEPTH = 16;
    public static final int MAX_DEPTH = 64;
    public static final Duration DEFAULT_CLOCK_WINDOW = Duration.ofSeconds(30);
    public static final Duration MIN_CLOCK_WINDOW = Duration.ofSeconds(5);
    public static final Duration MAX_CLOCK_WINDOW = Duration.ofSeconds(120);
    public static final Duration DEFAULT_REQUEST_TIMEOUT = Duration.ofSeconds(5);
    public static final Duration MAX_REQUEST_TIMEOUT = Duration.ofSeconds(60);
    public static final int DEFAULT_QUEUE = 1024;
    public static final int DEFAULT_SUBSCRIPTION_QUEUE = 256;
    public static final int DEFAULT_PENDING_REQUESTS = 1024;
    public static final int MAX_QUEUE = 10_000;
    /** Minimum secret length in UTF-8 bytes. */
    public static final int MIN_SECRET_BYTES = 32;

    public static final String DEFAULT_YAML = String.join("\n",
            "# G-Core messaging. Changes apply after a server restart.",
            "# transport: loopback (this server only) | redis (network of servers)",
            "# Secrets are only ${SECRET:key} or ${ENV:NAME} references; the network secret",
            "# must be at least 32 bytes and the same on every server of the network.",
            "schema-version: 1",
            "server-id: server",
            "network: main",
            "transport: loopback",
            "secret: ''",
            "previous-secret: ''",
            "redis:",
            "  host: 127.0.0.1",
            "  port: 6379",
            "  username: ''",
            "  password: ''",
            "  database: 0",
            "  tls: false",
            "limits:",
            "  max-frame-kib: 64",
            "  max-depth: 16",
            "  clock-window: 30s",
            "  request-timeout: 5s",
            "queues:",
            "  outbound: 1024",
            "  subscription: 256",
            "  pending-requests: 1024",
            "");

    private final String serverId;
    private final String network;
    private final Transport transport;
    private final String secretReference;
    private final String previousSecretReference;
    private final Redis redis;
    private final int maxFrameBytes;
    private final int maxDepth;
    private final Duration clockWindow;
    private final Duration requestTimeout;
    private final int outboundQueue;
    private final int subscriptionQueue;
    private final int pendingRequests;

    private MessagingSettings(Builder builder) {
        this.serverId = Objects.requireNonNull(builder.serverId, "serverId");
        this.network = Objects.requireNonNull(builder.network, "network");
        this.transport = Objects.requireNonNull(builder.transport, "transport");
        this.secretReference = Objects.requireNonNull(builder.secretReference, "secret");
        this.previousSecretReference = Objects.requireNonNull(builder.previousSecretReference, "previous");
        this.redis = Objects.requireNonNull(builder.redis, "redis");
        this.maxFrameBytes = builder.maxFrameKib * 1024;
        this.maxDepth = builder.maxDepth;
        this.clockWindow = Objects.requireNonNull(builder.clockWindow, "clockWindow");
        this.requestTimeout = Objects.requireNonNull(builder.requestTimeout, "requestTimeout");
        this.outboundQueue = builder.outboundQueue;
        this.subscriptionQueue = builder.subscriptionQueue;
        this.pendingRequests = builder.pendingRequests;
    }

    public static Builder builder() {
        return new Builder();
    }

    /** @return single-server defaults */
    public static MessagingSettings defaults() {
        return builder().build();
    }

    public String serverId() {
        return serverId;
    }

    public String network() {
        return network;
    }

    public Transport transport() {
        return transport;
    }

    public String secretReference() {
        return secretReference;
    }

    public String previousSecretReference() {
        return previousSecretReference;
    }

    public Redis redis() {
        return redis;
    }

    public int maxFrameBytes() {
        return maxFrameBytes;
    }

    public int maxDepth() {
        return maxDepth;
    }

    public Duration clockWindow() {
        return clockWindow;
    }

    public Duration requestTimeout() {
        return requestTimeout;
    }

    public int outboundQueue() {
        return outboundQueue;
    }

    public int subscriptionQueue() {
        return subscriptionQueue;
    }

    public int pendingRequests() {
        return pendingRequests;
    }

    /** Only the transport kind is printed: hosts and references stay out of logs. */
    @Override
    public String toString() {
        return "MessagingSettings{" + transport + '}';
    }

    /** Redis connection settings. */
    public static final class Redis {
        private final String host;
        private final int port;
        private final String username;
        private final String passwordReference;
        private final int database;
        private final boolean tls;

        public Redis(String host, int port, String username, String passwordReference,
                int database, boolean tls) {
            this.host = Objects.requireNonNull(host, "host");
            this.port = port;
            this.username = Objects.requireNonNull(username, "username");
            this.passwordReference = Objects.requireNonNull(passwordReference, "password");
            this.database = database;
            this.tls = tls;
        }

        public static Redis defaults() {
            return new Redis("127.0.0.1", 6379, "", "", 0, false);
        }

        public String host() {
            return host;
        }

        public int port() {
            return port;
        }

        public String username() {
            return username;
        }

        public String passwordReference() {
            return passwordReference;
        }

        public int database() {
            return database;
        }

        public boolean tls() {
            return tls;
        }

        @Override
        public String toString() {
            return "Redis{<redacted>}";
        }
    }

    /** Mutable builder used by the schema and tests. */
    public static final class Builder {
        private String serverId = "server";
        private String network = "main";
        private Transport transport = Transport.LOOPBACK;
        private String secretReference = "";
        private String previousSecretReference = "";
        private Redis redis = Redis.defaults();
        private int maxFrameKib = DEFAULT_MAX_FRAME_KIB;
        private int maxDepth = DEFAULT_MAX_DEPTH;
        private Duration clockWindow = DEFAULT_CLOCK_WINDOW;
        private Duration requestTimeout = DEFAULT_REQUEST_TIMEOUT;
        private int outboundQueue = DEFAULT_QUEUE;
        private int subscriptionQueue = DEFAULT_SUBSCRIPTION_QUEUE;
        private int pendingRequests = DEFAULT_PENDING_REQUESTS;

        public Builder serverId(String value) {
            serverId = value;
            return this;
        }

        public Builder network(String value) {
            network = value;
            return this;
        }

        public Builder transport(Transport value) {
            transport = value;
            return this;
        }

        public Builder secret(String reference) {
            secretReference = reference;
            return this;
        }

        public Builder previousSecret(String reference) {
            previousSecretReference = reference;
            return this;
        }

        public Builder redis(Redis value) {
            redis = value;
            return this;
        }

        public Builder maxFrameKib(int value) {
            maxFrameKib = value;
            return this;
        }

        public Builder maxDepth(int value) {
            maxDepth = value;
            return this;
        }

        public Builder clockWindow(Duration value) {
            clockWindow = value;
            return this;
        }

        public Builder requestTimeout(Duration value) {
            requestTimeout = value;
            return this;
        }

        public Builder outboundQueue(int value) {
            outboundQueue = value;
            return this;
        }

        public Builder subscriptionQueue(int value) {
            subscriptionQueue = value;
            return this;
        }

        public Builder pendingRequests(int value) {
            pendingRequests = value;
            return this;
        }

        public MessagingSettings build() {
            return new MessagingSettings(this);
        }
    }
}
