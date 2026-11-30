// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.permission.internal;

import java.util.Objects;
import xyz.gortex.gmcplugins.core.permission.PermissionProvider;
import xyz.gortex.gmcplugins.core.permission.PermissionProviderTier;

/** One provider and its stable registration order. */
public final class ProviderEntry {
    private final PermissionProvider provider;
    private final String id;
    private final PermissionProviderTier tier;
    private final long order;

    ProviderEntry(PermissionProvider provider, long order) {
        this.provider = Objects.requireNonNull(provider, "provider");
        this.id = Objects.requireNonNull(provider.id(), "provider id");
        this.tier = Objects.requireNonNull(provider.tier(), "provider tier");
        this.order = order;
    }

    public PermissionProvider provider() {
        return provider;
    }

    String id() {
        return id;
    }

    PermissionProviderTier tier() {
        return tier;
    }

    long order() {
        return order;
    }
}
