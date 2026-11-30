// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.messaging.redis.internal;

import java.util.Optional;
import xyz.gortex.gmcplugins.core.config.SecretValue;
import xyz.gortex.gmcplugins.core.messaging.internal.MessagingSettings;
import xyz.gortex.gmcplugins.core.messaging.internal.TransportFactory;
import xyz.gortex.gmcplugins.core.messaging.spi.MessageTransport;

/** Creates {@link RedisTransport} instances over Jedis for {@code transport: redis}. */
public final class RedisTransportFactory implements TransportFactory {
    @Override
    public MessageTransport create(MessagingSettings settings, Optional<SecretValue> password) {
        return new RedisTransport(new JedisConnector(settings.redis(), password, "gcore-" + settings.serverId()),
                settings.outboundQueue());
    }
}
