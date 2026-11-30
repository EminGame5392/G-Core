// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.gui.spi;

import java.util.Objects;
import java.util.UUID;
import xyz.gortex.gmcplugins.core.gui.GuiScreen;
import xyz.gortex.gmcplugins.core.gui.GuiSubject;

/** Immutable screen revision passed to a platform adapter. */
public final class GuiView {
    private final UUID sessionId;
    private final long revision;
    private final GuiSubject subject;
    private final GuiScreen screen;

    private GuiView(UUID sessionId, long revision, GuiSubject subject, GuiScreen screen) {
        this.sessionId = Objects.requireNonNull(sessionId, "sessionId");
        if (revision < 0L) throw new IllegalArgumentException("revision must not be negative");
        this.revision = revision;
        this.subject = Objects.requireNonNull(subject, "subject");
        this.screen = Objects.requireNonNull(screen, "screen");
    }

    public static GuiView of(
            UUID sessionId, long revision, GuiSubject subject, GuiScreen screen) {
        return new GuiView(sessionId, revision, subject, screen);
    }

    public UUID sessionId() { return sessionId; }
    public long revision() { return revision; }
    public GuiSubject subject() { return subject; }
    public GuiScreen screen() { return screen; }
}
