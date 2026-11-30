// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.messaging;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

/** Recipient of a message: every server, one server or the server where a player is. */
public final class MessageTarget {
    /** Server id pattern used in {@code messaging.yml} and targets. */
    public static final String SERVER_ID_PATTERN = "[a-z0-9][a-z0-9-]{0,31}";

    private static final Pattern SERVER_ID = Pattern.compile(SERVER_ID_PATTERN);
    private static final MessageTarget BROADCAST = new MessageTarget(Kind.BROADCAST, null, null);

    /** Target kind. */
    public enum Kind { BROADCAST, SERVER, PLAYER }

    private final Kind kind;
    private final String serverId;
    private final UUID playerId;

    private MessageTarget(Kind kind, String serverId, UUID playerId) {
        this.kind = kind;
        this.serverId = serverId;
        this.playerId = playerId;
    }

    /** @return every server of the network, the sender included */
    public static MessageTarget broadcast() {
        return BROADCAST;
    }

    public static MessageTarget server(String serverId) {
        Objects.requireNonNull(serverId, "serverId");
        if (!SERVER_ID.matcher(serverId).matches()) {
            throw new IllegalArgumentException("serverId is invalid: " + serverId);
        }
        return new MessageTarget(Kind.SERVER, serverId, null);
    }

    /**
     * Delivers to the server where the player is online at arrival. During a server switch the
     * message may be lost or handled twice.
     *
     * @param playerId player UUID
     * @return player target
     */
    public static MessageTarget player(UUID playerId) {
        return new MessageTarget(Kind.PLAYER, null, Objects.requireNonNull(playerId, "playerId"));
    }

    public Kind kind() {
        return kind;
    }

    public Optional<String> serverId() {
        return Optional.ofNullable(serverId);
    }

    public Optional<UUID> playerId() {
        return Optional.ofNullable(playerId);
    }

    @Override
    public boolean equals(Object other) {
        if (!(other instanceof MessageTarget)) {
            return false;
        }
        MessageTarget that = (MessageTarget) other;
        return kind == that.kind && Objects.equals(serverId, that.serverId)
                && Objects.equals(playerId, that.playerId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(kind, serverId, playerId);
    }

    /** Player UUIDs are not printed. */
    @Override
    public String toString() {
        return kind == Kind.SERVER ? "MessageTarget{server " + serverId + '}' : "MessageTarget{" + kind + '}';
    }
}
