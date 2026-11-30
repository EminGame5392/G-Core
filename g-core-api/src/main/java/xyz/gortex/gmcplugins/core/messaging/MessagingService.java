// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.messaging;

import java.util.Optional;

/** Typed messaging between servers of one network. */
public interface MessagingService {
    /** @return this server's id, empty until {@code messaging.yml} is loaded */
    Optional<String> serverId();

    MessagingStatus status();

    /**
     * Opens a scope for the owner's listeners, responders and requests.
     *
     * @param ownerId plugin id, pattern {@code [a-z0-9][a-z0-9._-]{0,63}}
     * @return new scope
     */
    MessagingScope openScope(String ownerId);
}
