// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.gui;

import java.util.Objects;
import java.util.UUID;

/** Immutable notification that a GUI session ended. */
public final class GuiCloseEvent {
    private final UUID sessionId;
    private final long revision;
    private final GuiSubject subject;
    private final GuiCloseReason reason;

    private GuiCloseEvent(
            UUID sessionId, long revision, GuiSubject subject, GuiCloseReason reason) {
        this.sessionId = Objects.requireNonNull(sessionId, "sessionId");
        if (revision < 0L) throw new IllegalArgumentException("revision must not be negative");
        this.revision = revision;
        this.subject = Objects.requireNonNull(subject, "subject");
        this.reason = Objects.requireNonNull(reason, "reason");
    }

    public static GuiCloseEvent of(
            UUID sessionId, long revision, GuiSubject subject, GuiCloseReason reason) {
        return new GuiCloseEvent(sessionId, revision, subject, reason);
    }

    public UUID sessionId() { return sessionId; }
    public long revision() { return revision; }
    public GuiSubject subject() { return subject; }
    public GuiCloseReason reason() { return reason; }
}
