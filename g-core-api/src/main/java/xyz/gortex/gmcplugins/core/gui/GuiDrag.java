// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.gui;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** Immutable drag captured against one screen revision. */
public final class GuiDrag {
    private final UUID sessionId;
    private final long revision;
    private final GuiSubject subject;
    private final Set<Integer> slots;

    private GuiDrag(UUID sessionId, long revision, GuiSubject subject, Set<Integer> slots) {
        this.sessionId = Objects.requireNonNull(sessionId, "sessionId");
        if (revision < 0L) throw new IllegalArgumentException("revision must not be negative");
        this.revision = revision;
        this.subject = Objects.requireNonNull(subject, "subject");
        LinkedHashSet<Integer> copy = new LinkedHashSet<Integer>(
                Objects.requireNonNull(slots, "slots"));
        if (copy.isEmpty()) throw new IllegalArgumentException("slots must not be empty");
        for (Integer slot : copy) {
            if (slot == null || slot.intValue() < 0) {
                throw new IllegalArgumentException("slots must be non-negative");
            }
        }
        this.slots = Collections.unmodifiableSet(copy);
    }

    public static GuiDrag of(
            UUID sessionId, long revision, GuiSubject subject, Set<Integer> slots) {
        return new GuiDrag(sessionId, revision, subject, slots);
    }

    public UUID sessionId() { return sessionId; }
    public long revision() { return revision; }
    public GuiSubject subject() { return subject; }
    public Set<Integer> slots() { return slots; }
}
