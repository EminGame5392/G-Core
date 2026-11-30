// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.config.internal;

import java.nio.file.Path;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.atomic.AtomicBoolean;
import xyz.gortex.gmcplugins.core.config.ConfigurationRegistration;
import xyz.gortex.gmcplugins.core.config.ConfigurationSnapshot;
import xyz.gortex.gmcplugins.core.result.GCoreResult;

final class DefaultConfigurationRegistration<T> implements ConfigurationRegistration<T> {
    private final DefaultConfigurationService owner;
    private final String id;
    private final AtomicBoolean closed = new AtomicBoolean();

    DefaultConfigurationRegistration(DefaultConfigurationService owner, String id) {
        this.owner = owner;
        this.id = id;
    }

    @Override
    public ConfigurationSnapshot<T> snapshot() {
        ensureOpen();
        return owner.snapshot(id);
    }

    @Override
    public CompletionStage<GCoreResult<Path>> writeMigrated() {
        ensureOpen();
        return owner.writeMigrated(id);
    }

    @Override
    public void close() {
        if (closed.compareAndSet(false, true)) {
            owner.remove(id, this);
        }
    }

    private void ensureOpen() {
        if (closed.get()) {
            throw new IllegalStateException("Configuration registration is closed");
        }
    }
}
