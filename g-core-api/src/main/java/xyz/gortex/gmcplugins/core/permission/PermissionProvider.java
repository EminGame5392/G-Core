// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.permission;

/** Synchronous, I/O-free permission provider. */
public interface PermissionProvider {
    String id();

    PermissionProviderTier tier();

    PermissionDecision check(PermissionRequest request);
}
