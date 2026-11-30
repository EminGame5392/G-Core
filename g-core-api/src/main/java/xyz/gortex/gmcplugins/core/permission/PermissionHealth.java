// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.permission;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import xyz.gortex.gmcplugins.core.result.GCoreProblem;

/** Immutable health snapshot of the active permission chain. */
public final class PermissionHealth {
    private final List<String> activeProviders;
    private final GCoreProblem problem;

    private PermissionHealth(List<String> activeProviders, GCoreProblem problem) {
        this.activeProviders = Collections.unmodifiableList(
                new ArrayList<String>(
                        Objects.requireNonNull(activeProviders, "activeProviders")));
        for (String provider : this.activeProviders) {
            Objects.requireNonNull(provider, "provider");
        }
        this.problem = problem;
    }

    public static PermissionHealth healthy(List<String> activeProviders) {
        return new PermissionHealth(activeProviders, null);
    }

    public static PermissionHealth degraded(
            List<String> activeProviders, GCoreProblem problem) {
        return new PermissionHealth(
                activeProviders, Objects.requireNonNull(problem, "problem"));
    }

    public boolean healthy() {
        return problem == null;
    }

    public List<String> activeProviders() {
        return activeProviders;
    }

    public Optional<GCoreProblem> problem() {
        return Optional.ofNullable(problem);
    }
}
