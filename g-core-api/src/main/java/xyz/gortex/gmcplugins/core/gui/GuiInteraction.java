// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.gui;

import java.util.Objects;
import java.util.UUID;

/** Immutable click captured against one screen revision. */
public final class GuiInteraction {
    private final UUID sessionId;
    private final long revision;
    private final GuiSubject subject;
    private final int slot;
    private final GuiClickType type;

    private GuiInteraction(
            UUID sessionId, long revision, GuiSubject subject, int slot, GuiClickType type) {
        this.sessionId = Objects.requireNonNull(sessionId, "sessionId");
        if (revision < 0L) throw new IllegalArgumentException("revision must not be negative");
        if (slot < 0) throw new IllegalArgumentException("slot must not be negative");
        this.revision = revision;
        this.subject = Objects.requireNonNull(subject, "subject");
        this.slot = slot;
        this.type = Objects.requireNonNull(type, "type");
    }

    public static GuiInteraction of(
            UUID sessionId, long revision, GuiSubject subject, int slot, GuiClickType type) {
        return new GuiInteraction(sessionId, revision, subject, slot, type);
    }

    public UUID sessionId() { return sessionId; }
    public long revision() { return revision; }
    public GuiSubject subject() { return subject; }
    public int slot() { return slot; }
    public GuiClickType type() { return type; }
}
