// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.permission;

/** Lifecycle handle for a registered permission provider. */
public interface PermissionProviderRegistration extends AutoCloseable {
    PermissionProvider provider();

    @Override
    void close();
}
