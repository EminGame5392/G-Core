// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.config;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import xyz.gortex.gmcplugins.core.result.GCoreProblem;

/** Immutable validation outcome. */
public final class ConfigValidation {
    private static final ConfigValidation VALID =
            new ConfigValidation(
                    Collections.<GCoreProblem>emptyList(),
                    Collections.<GCoreProblem>emptyList());

    private final List<GCoreProblem> problems;
    private final List<GCoreProblem> warnings;

    private ConfigValidation(List<GCoreProblem> problems, List<GCoreProblem> warnings) {
        this.problems = Collections.unmodifiableList(
                new ArrayList<GCoreProblem>(Objects.requireNonNull(problems, "problems")));
        this.warnings = Collections.unmodifiableList(
                new ArrayList<GCoreProblem>(Objects.requireNonNull(warnings, "warnings")));
        for (GCoreProblem problem : this.problems) {
            Objects.requireNonNull(problem, "problem");
        }
        for (GCoreProblem warning : this.warnings) {
            Objects.requireNonNull(warning, "warning");
        }
    }

    public static ConfigValidation valid() {
        return VALID;
    }

    public static ConfigValidation invalid(List<GCoreProblem> problems) {
        if (Objects.requireNonNull(problems, "problems").isEmpty()) {
            throw new IllegalArgumentException("Invalid validation must contain a problem");
        }
        return new ConfigValidation(problems, Collections.<GCoreProblem>emptyList());
    }

    public static ConfigValidation validWithWarnings(List<GCoreProblem> warnings) {
        if (Objects.requireNonNull(warnings, "warnings").isEmpty()) {
            return VALID;
        }
        return new ConfigValidation(Collections.<GCoreProblem>emptyList(), warnings);
    }

    public boolean isValid() {
        return problems.isEmpty();
    }

    public List<GCoreProblem> problems() {
        return problems;
    }

    public List<GCoreProblem> warnings() {
        return warnings;
    }
}
