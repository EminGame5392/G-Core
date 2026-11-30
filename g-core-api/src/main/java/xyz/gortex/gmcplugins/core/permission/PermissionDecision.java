// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.permission;

import java.util.Objects;
import java.util.Optional;
import xyz.gortex.gmcplugins.core.result.GCoreProblem;

/** Provider decision for one permission request. */
public final class PermissionDecision {
    private final PermissionValue value;
    private final String providerId;
    private final GCoreProblem problem;

    private PermissionDecision(
            PermissionValue value, String providerId, GCoreProblem problem) {
        this.value = Objects.requireNonNull(value, "value");
        this.providerId = requireProviderId(providerId);
        this.problem = problem;
    }

    public static PermissionDecision allow(String providerId) {
        return new PermissionDecision(PermissionValue.ALLOW, providerId, null);
    }

    public static PermissionDecision deny(String providerId) {
        return new PermissionDecision(PermissionValue.DENY, providerId, null);
    }

    public static PermissionDecision undefined(String providerId) {
        return new PermissionDecision(PermissionValue.UNDEFINED, providerId, null);
    }

    public static PermissionDecision failure(String providerId, GCoreProblem problem) {
        return new PermissionDecision(
                PermissionValue.DENY, providerId, Objects.requireNonNull(problem, "problem"));
    }

    public PermissionValue value() {
        return value;
    }

    public String providerId() {
        return providerId;
    }

    public boolean isAllowed() {
        return value == PermissionValue.ALLOW && problem == null;
    }

    public Optional<GCoreProblem> problem() {
        return Optional.ofNullable(problem);
    }

    private static String requireProviderId(String value) {
        Objects.requireNonNull(value, "providerId");
        if (!value.matches("[a-z0-9][a-z0-9._-]{0,63}")) {
            throw new IllegalArgumentException("providerId is invalid");
        }
        return value;
    }
}
