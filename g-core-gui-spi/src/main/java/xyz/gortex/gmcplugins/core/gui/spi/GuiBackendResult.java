// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.gui.spi;

import java.util.Objects;
import java.util.Optional;

/** Immutable outcome returned by a GUI platform adapter. */
public final class GuiBackendResult {
    public enum Status { OPENED, APPLIED, CLOSED, UNAVAILABLE, FAILED }

    private static final GuiBackendResult APPLIED =
            new GuiBackendResult(Status.APPLIED, null);
    private static final GuiBackendResult CLOSED =
            new GuiBackendResult(Status.CLOSED, null);
    private static final GuiBackendResult UNAVAILABLE =
            new GuiBackendResult(Status.UNAVAILABLE, null);
    private static final GuiBackendResult FAILED =
            new GuiBackendResult(Status.FAILED, null);

    private final Status status;
    private final GuiBackendSession session;

    private GuiBackendResult(Status status, GuiBackendSession session) {
        this.status = Objects.requireNonNull(status, "status");
        this.session = session;
    }

    public static GuiBackendResult opened(GuiBackendSession session) {
        return new GuiBackendResult(
                Status.OPENED, Objects.requireNonNull(session, "session"));
    }

    public static GuiBackendResult applied() { return APPLIED; }
    public static GuiBackendResult closed() { return CLOSED; }
    public static GuiBackendResult unavailable() { return UNAVAILABLE; }
    public static GuiBackendResult failed() { return FAILED; }
    public Status status() { return status; }
    public Optional<GuiBackendSession> session() { return Optional.ofNullable(session); }
}
