// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.permission;

/** Evaluates permission requests through an ordered provider chain. */
public interface PermissionService {
    PermissionDecision check(PermissionRequest request);

    boolean isAllowed(PermissionRequest request);

    PermissionProviderRegistration register(PermissionProvider provider);

    PermissionHealth health();
}
