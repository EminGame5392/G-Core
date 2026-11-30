// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.messaging.redis.internal;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import redis.clients.jedis.DefaultJedisClientConfig;
import redis.clients.jedis.HostAndPort;
import redis.clients.jedis.Jedis;
import redis.clients.jedis.JedisClientConfig;
import redis.clients.jedis.JedisPubSub;
import redis.clients.jedis.SslOptions;
import redis.clients.jedis.SslVerifyMode;
import xyz.gortex.gmcplugins.core.config.SecretValue;
import xyz.gortex.gmcplugins.core.messaging.internal.MessagingSettings;

/** {@link RedisConnector} over a plain Jedis connection without a pool. */
final class JedisConnector implements RedisConnector {
    static final int CONNECT_TIMEOUT_MILLIS = 5_000;
    static final int SOCKET_TIMEOUT_MILLIS = 5_000;

    private final HostAndPort address;
    private final JedisClientConfig config;

    JedisConnector(MessagingSettings.Redis redis, Optional<SecretValue> password, String clientName) {
        Objects.requireNonNull(redis, "redis");
        this.address = new HostAndPort(redis.host(), redis.port());
        this.config = config(redis, password, clientName);
    }

    static JedisClientConfig config(MessagingSettings.Redis redis, Optional<SecretValue> password,
            String clientName) {
        DefaultJedisClientConfig.Builder builder = DefaultJedisClientConfig.builder()
                .connectionTimeoutMillis(CONNECT_TIMEOUT_MILLIS)
                .socketTimeoutMillis(SOCKET_TIMEOUT_MILLIS)
                .database(redis.database())
                .clientName(clientName);
        if (!redis.username().isEmpty()) {
            builder.user(redis.username());
        }
        if (password.isPresent()) {
            char[] secret = password.get().reveal();
            try {
                builder.password(new String(secret));
            } finally {
                Arrays.fill(secret, '\0');
            }
        }
        if (redis.tls()) {
            // FULL: the JVM trust store must accept the certificate and its name must match the host.
            builder.sslOptions(SslOptions.builder().sslVerifyMode(SslVerifyMode.FULL).build());
        }
        return builder.build();
    }

    @Override
    public RedisLink open() {
        Jedis jedis = new Jedis(address, config);
        try {
            jedis.ping();
            return new JedisLink(jedis);
        } catch (RuntimeException failure) {
            jedis.close();
            throw failure;
        }
    }

    private static final class JedisLink implements RedisLink {
        private final Jedis jedis;
        private volatile JedisPubSub pubSub;

        private JedisLink(Jedis jedis) {
            this.jedis = jedis;
        }

        @Override
        public void publish(String channel, String message) {
            jedis.publish(channel, message);
        }

        @Override
        public void subscribe(List<String> channels, Subscriber subscriber) {
            JedisPubSub value = new JedisPubSub() {
                @Override
                public void onSubscribe(String channel, int subscribedChannels) {
                    if (subscribedChannels == channels.size()) {
                        subscriber.subscribed();
                    }
                }

                @Override
                public void onMessage(String channel, String message) {
                    subscriber.message(channel, message);
                }
            };
            pubSub = value;
            jedis.subscribe(value, channels.toArray(new String[0]));
        }

        @Override
        public void unsubscribe() {
            JedisPubSub value = pubSub;
            if (value != null) {
                try {
                    value.unsubscribe();
                } catch (RuntimeException ignored) {
                    // The connection is already broken; close() releases it.
                }
            }
        }

        @Override
        public void close() {
            try {
                jedis.close();
            } catch (RuntimeException ignored) {
                // Closing a broken socket must not mask the original failure.
            }
        }
    }
}
