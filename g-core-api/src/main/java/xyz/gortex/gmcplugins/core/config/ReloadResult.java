// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.config;

import java.util.Objects;
import java.util.Optional;
import xyz.gortex.gmcplugins.core.result.GCoreProblem;

/** Result of an atomic configuration reload attempt. */
public final class ReloadResult {
    private final long previousRevision;
    private final long activeRevision;
    private final GCoreProblem problem;

    private ReloadResult(long previousRevision, long activeRevision, GCoreProblem problem) {
        if (previousRevision < 0 || activeRevision < 0) {
            throw new IllegalArgumentException("revisions must not be negative");
        }
        this.previousRevision = previousRevision;
        this.activeRevision = activeRevision;
        this.problem = problem;
    }

    public static ReloadResult applied(long previousRevision, long activeRevision) {
        if (activeRevision <= previousRevision) {
            throw new IllegalArgumentException("activeRevision must advance");
        }
        return new ReloadResult(previousRevision, activeRevision, null);
    }

    public static ReloadResult rejected(long activeRevision, GCoreProblem problem) {
        return new ReloadResult(
                activeRevision, activeRevision, Objects.requireNonNull(problem, "problem"));
    }

    public boolean applied() {
        return problem == null;
    }

    public long previousRevision() {
        return previousRevision;
    }

    public long activeRevision() {
        return activeRevision;
    }

    public Optional<GCoreProblem> problem() {
        return Optional.ofNullable(problem);
    }
}
