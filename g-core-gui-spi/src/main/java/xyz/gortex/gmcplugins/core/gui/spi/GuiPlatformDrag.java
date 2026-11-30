// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.gui.spi;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;

/** Cancelled native drag normalized by a platform adapter. */
public final class GuiPlatformDrag {
    private final long revision;
    private final Set<Integer> slots;

    private GuiPlatformDrag(long revision, Set<Integer> slots) {
        if (revision < 0L) throw new IllegalArgumentException("revision must not be negative");
        LinkedHashSet<Integer> copy = new LinkedHashSet<Integer>(
                Objects.requireNonNull(slots, "slots"));
        if (copy.isEmpty()) throw new IllegalArgumentException("slots must not be empty");
        for (Integer slot : copy) {
            if (slot == null || slot.intValue() < 0) {
                throw new IllegalArgumentException("slots must be non-negative");
            }
        }
        this.revision = revision;
        this.slots = Collections.unmodifiableSet(copy);
    }

    public static GuiPlatformDrag cancelled(long revision, Set<Integer> slots) {
        return new GuiPlatformDrag(revision, slots);
    }

    public long revision() { return revision; }
    public Set<Integer> slots() { return slots; }
    public boolean nativeOperationCancelled() { return true; }
}
