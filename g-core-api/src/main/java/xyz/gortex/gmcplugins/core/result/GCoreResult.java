// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.result;

import java.util.Objects;
import java.util.Optional;

/** Holds either a value or an expected problem. */
public final class GCoreResult<T> {
    private final T value;
    private final GCoreProblem problem;

    private GCoreResult(T value, GCoreProblem problem) {
        if ((value == null) == (problem == null)) {
            throw new IllegalArgumentException("Result must contain exactly one side");
        }
        this.value = value;
        this.problem = problem;
    }

    public static <T> GCoreResult<T> success(T value) {
        return new GCoreResult<T>(Objects.requireNonNull(value, "value"), null);
    }

    public static <T> GCoreResult<T> failure(GCoreProblem problem) {
        return new GCoreResult<T>(null, Objects.requireNonNull(problem, "problem"));
    }

    public boolean isSuccess() {
        return problem == null;
    }

    public Optional<T> value() {
        return Optional.ofNullable(value);
    }

    public Optional<GCoreProblem> problem() {
        return Optional.ofNullable(problem);
    }
}
