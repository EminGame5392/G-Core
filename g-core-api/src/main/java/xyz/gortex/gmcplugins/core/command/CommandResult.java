// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.command;

import java.util.Objects;
import java.util.Optional;
import xyz.gortex.gmcplugins.core.localization.LocalizedMessage;
import xyz.gortex.gmcplugins.core.result.GCoreProblem;

/** Outcome returned by command execution. */
public final class CommandResult {
    public enum Status {
        SUCCESS,
        REJECTED,
        FAILURE
    }

    private final Status status;
    private final LocalizedMessage message;
    private final GCoreProblem problem;

    private CommandResult(Status status, LocalizedMessage message, GCoreProblem problem) {
        this.status = Objects.requireNonNull(status, "status");
        this.message = message;
        this.problem = problem;
        if (status == Status.FAILURE && problem == null) {
            throw new IllegalArgumentException("failure must contain a problem");
        }
        if (status != Status.FAILURE && problem != null) {
            throw new IllegalArgumentException("only failure may contain a problem");
        }
    }

    public static CommandResult success(LocalizedMessage message) {
        return new CommandResult(Status.SUCCESS, message, null);
    }

    public static CommandResult rejected(LocalizedMessage message) {
        return new CommandResult(
                Status.REJECTED, Objects.requireNonNull(message, "message"), null);
    }

    public static CommandResult failure(GCoreProblem problem) {
        return new CommandResult(
                Status.FAILURE, null, Objects.requireNonNull(problem, "problem"));
    }

    public Status status() {
        return status;
    }

    public Optional<LocalizedMessage> message() {
        return Optional.ofNullable(message);
    }

    public Optional<GCoreProblem> problem() {
        return Optional.ofNullable(problem);
    }
}
