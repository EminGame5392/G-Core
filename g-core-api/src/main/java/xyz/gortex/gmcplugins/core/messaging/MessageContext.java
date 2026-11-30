// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.messaging;

import java.util.Objects;
import java.util.UUID;

/** Verified metadata of a received message. */
public final class MessageContext {
    private final UUID messageId;
    private final String sourceServerId;
    private final long sentAtMillis;
    private final MessageTarget target;

    private MessageContext(UUID messageId, String sourceServerId, long sentAtMillis, MessageTarget target) {
        this.messageId = Objects.requireNonNull(messageId, "messageId");
        this.sourceServerId = MessageTarget.server(sourceServerId).serverId().get();
        this.sentAtMillis = sentAtMillis;
        this.target = Objects.requireNonNull(target, "target");
    }

    public static MessageContext of(
            UUID messageId, String sourceServerId, long sentAtMillis, MessageTarget target) {
        return new MessageContext(messageId, sourceServerId, sentAtMillis, target);
    }

    public UUID messageId() {
        return messageId;
    }

    public String sourceServerId() {
        return sourceServerId;
    }

    /** @return sender clock, epoch milliseconds */
    public long sentAtMillis() {
        return sentAtMillis;
    }

    public MessageTarget target() {
        return target;
    }

    @Override
    public String toString() {
        return "MessageContext{" + messageId + " from " + sourceServerId + '}';
    }
}
