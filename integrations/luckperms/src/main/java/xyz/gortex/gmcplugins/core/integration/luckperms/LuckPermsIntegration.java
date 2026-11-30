// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.integration.luckperms;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;
import net.luckperms.api.LuckPerms;
import xyz.gortex.gmcplugins.core.permission.PermissionProviderRegistration;
import xyz.gortex.gmcplugins.core.permission.PermissionService;

/** Lifecycle owner for the optional injected LuckPerms provider. */
public final class LuckPermsIntegration implements AutoCloseable {
    public enum State {
        UNAVAILABLE,
        STARTING,
        AVAILABLE,
        DEGRADED,
        STOPPED
    }

    private final PermissionService permissions;
    private final LuckPerms luckPerms;
    private final AtomicReference<State> state =
            new AtomicReference<State>(State.UNAVAILABLE);
    private PermissionProviderRegistration registration;

    public LuckPermsIntegration(PermissionService permissions, LuckPerms luckPerms) {
        this.permissions = Objects.requireNonNull(permissions, "permissions");
        this.luckPerms = Objects.requireNonNull(luckPerms, "luckPerms");
    }

    public synchronized boolean start() {
        if (!state.compareAndSet(State.UNAVAILABLE, State.STARTING)) {
            return state.get() == State.AVAILABLE;
        }
        try {
            registration = permissions.register(new LuckPermsPermissionProvider(luckPerms));
            state.set(State.AVAILABLE);
            return true;
        } catch (RuntimeException error) {
            state.set(State.DEGRADED);
            return false;
        }
    }

    public State state() {
        return state.get();
    }

    @Override
    public synchronized void close() {
        if (registration != null) {
            registration.close();
            registration = null;
        }
        state.set(State.STOPPED);
    }
}
