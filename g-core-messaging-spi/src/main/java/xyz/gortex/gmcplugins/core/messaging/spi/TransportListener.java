// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.messaging.spi;

import xyz.gortex.gmcplugins.core.messaging.MessagingStatus;

/** Callbacks of a {@link MessageTransport}; invoked on transport threads. */
public interface TransportListener {
    /**
     * Receives an untrusted frame. Must return quickly.
     *
     * @param channel channel the frame arrived on
     * @param frame raw frame text
     */
    void onFrame(String channel, String frame);

    void onStatus(MessagingStatus status);
}
