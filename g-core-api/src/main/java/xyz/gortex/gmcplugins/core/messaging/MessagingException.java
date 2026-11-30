// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.messaging;

import java.util.Objects;
import xyz.gortex.gmcplugins.core.result.GCoreProblem;

/** Failure of a messaging operation; {@link #code()} is one of the constants. */
public final class MessagingException extends RuntimeException {
    public static final String TIMEOUT = "MSG_TIMEOUT";
    public static final String UNAVAILABLE = "MSG_UNAVAILABLE";
    public static final String QUEUE_FULL = "MSG_QUEUE_FULL";
    public static final String TOO_LARGE = "MSG_TOO_LARGE";
    public static final String NO_RESPONDER = "MSG_NO_RESPONDER";
    public static final String REMOTE_FAILED = "MSG_REMOTE_FAILED";
    public static final String REJECTED = "MSG_REJECTED";
    public static final String CLOSED = "MSG_CLOSED";
    public static final String FORMAT = "MSG_FORMAT";

    private static final long serialVersionUID = 1L;

    private final transient GCoreProblem problem;

    public MessagingException(GCoreProblem problem, Throwable cause) {
        super(Objects.requireNonNull(problem, "problem").code(), cause);
        this.problem = problem;
    }

    public GCoreProblem problem() {
        return problem;
    }

    public String code() {
        return problem.code();
    }
}
