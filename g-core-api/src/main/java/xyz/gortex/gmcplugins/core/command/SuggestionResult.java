// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.command;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import xyz.gortex.gmcplugins.core.result.GCoreProblem;

/** Immutable suggestions or a safe failure. */
public final class SuggestionResult {
    private final List<String> suggestions;
    private final GCoreProblem problem;

    private SuggestionResult(List<String> suggestions, GCoreProblem problem) {
        this.suggestions = Collections.unmodifiableList(
                new ArrayList<String>(Objects.requireNonNull(suggestions, "suggestions")));
        for (String suggestion : this.suggestions) {
            Objects.requireNonNull(suggestion, "suggestion");
        }
        this.problem = problem;
    }

    public static SuggestionResult of(List<String> suggestions) {
        return new SuggestionResult(suggestions, null);
    }

    public static SuggestionResult failure(GCoreProblem problem) {
        return new SuggestionResult(
                Collections.<String>emptyList(), Objects.requireNonNull(problem, "problem"));
    }

    public boolean isSuccess() {
        return problem == null;
    }

    public List<String> suggestions() {
        return suggestions;
    }

    public Optional<GCoreProblem> problem() {
        return Optional.ofNullable(problem);
    }
}
