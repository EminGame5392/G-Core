// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.gui;

import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;
import xyz.gortex.gmcplugins.core.result.GCoreProblem;

/** Result of opening, updating or closing a GUI session. */
public final class GuiResult {
    public enum Status { OPENED, UPDATED, CLOSED, STALE, REJECTED, FAILED }

    private final Status status;
    private final GuiSession session;
    private final Long revision;
    private final GCoreProblem problem;

    private GuiResult(
            Status status, GuiSession session, Long revision, GCoreProblem problem) {
        this.status = Objects.requireNonNull(status, "status");
        this.session = session;
        this.revision = revision;
        this.problem = problem;
    }

    public static GuiResult opened(GuiSession session) {
        GuiSession checked = Objects.requireNonNull(session, "session");
        return new GuiResult(Status.OPENED, checked, Long.valueOf(checked.revision()), null);
    }

    public static GuiResult updated(long revision) {
        return success(Status.UPDATED, revision);
    }

    public static GuiResult closed(long revision) {
        return success(Status.CLOSED, revision);
    }

    public static GuiResult failure(Status status, GCoreProblem problem) {
        if (status != Status.STALE && status != Status.REJECTED && status != Status.FAILED) {
            throw new IllegalArgumentException("status is not a failure state");
        }
        return new GuiResult(status, null, null, Objects.requireNonNull(problem, "problem"));
    }

    public Status status() { return status; }
    public boolean successful() {
        return status == Status.OPENED || status == Status.UPDATED || status == Status.CLOSED;
    }
    public Optional<GuiSession> session() { return Optional.ofNullable(session); }
    public OptionalLong revision() {
        return revision == null ? OptionalLong.empty() : OptionalLong.of(revision.longValue());
    }
    public Optional<GCoreProblem> problem() { return Optional.ofNullable(problem); }

    private static GuiResult success(Status status, long revision) {
        if (revision < 0L) throw new IllegalArgumentException("revision must not be negative");
        return new GuiResult(status, null, Long.valueOf(revision), null);
    }
}
