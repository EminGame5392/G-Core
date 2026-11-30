// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.messaging.internal;

import java.util.Optional;
import xyz.gortex.gmcplugins.core.config.SecretValue;
import xyz.gortex.gmcplugins.core.messaging.spi.MessageTransport;

/** Creates the network transport for {@code transport: redis}; implemented outside this module. */
@FunctionalInterface
public interface TransportFactory {
    /** Factory of a platform without a network transport. */
    TransportFactory NONE = (settings, password) -> {
        throw new IllegalStateException("No network transport is available");
    };

    /**
     * Creates a transport that is not started yet.
     *
     * @param settings validated settings
     * @param password resolved Redis password, if configured
     * @return transport
     */
    MessageTransport create(MessagingSettings settings, Optional<SecretValue> password);
}
