// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.permission.internal;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import xyz.gortex.gmcplugins.core.permission.PermissionProvider;
import xyz.gortex.gmcplugins.core.permission.PermissionProviderRegistration;

/** Atomically publishes immutable ordered provider snapshots. */
public final class ProviderChain {
    private static final Comparator<ProviderEntry> ORDER =
            Comparator.comparingInt((ProviderEntry entry) -> entry.tier().ordinal())
                    .thenComparingLong(ProviderEntry::order);

    private final AtomicReference<List<ProviderEntry>> entries =
            new AtomicReference<List<ProviderEntry>>(Collections.<ProviderEntry>emptyList());
    private final AtomicLong registrationOrder = new AtomicLong();

    public PermissionProviderRegistration register(PermissionProvider provider) {
        PermissionProvider checked = Objects.requireNonNull(provider, "provider");
        requireProvider(checked);
        ProviderEntry entry;
        synchronized (this) {
            for (ProviderEntry existing : entries.get()) {
                if (existing.id().equals(checked.id())) {
                    throw new IllegalArgumentException(
                            "Permission provider is already registered: " + checked.id());
                }
            }
            entry = new ProviderEntry(checked, registrationOrder.getAndIncrement());
            List<ProviderEntry> replacement = new ArrayList<ProviderEntry>(entries.get());
            replacement.add(entry);
            replacement.sort(ORDER);
            entries.set(Collections.unmodifiableList(replacement));
        }
        return new Registration(entry);
    }

    public List<ProviderEntry> snapshot() {
        return entries.get();
    }

    private synchronized void remove(ProviderEntry entry) {
        List<ProviderEntry> current = entries.get();
        if (!current.contains(entry)) {
            return;
        }
        List<ProviderEntry> replacement = new ArrayList<ProviderEntry>(current);
        replacement.remove(entry);
        entries.set(Collections.unmodifiableList(replacement));
    }

    private static void requireProvider(PermissionProvider provider) {
        Objects.requireNonNull(provider.id(), "provider id");
        Objects.requireNonNull(provider.tier(), "provider tier");
        if (!provider.id().matches("[a-z0-9][a-z0-9._-]{0,63}")) {
            throw new IllegalArgumentException("Permission provider id is invalid");
        }
    }

    private final class Registration implements PermissionProviderRegistration {
        private final ProviderEntry entry;
        private final AtomicBoolean closed = new AtomicBoolean();

        private Registration(ProviderEntry entry) {
            this.entry = entry;
        }

        @Override
        public PermissionProvider provider() {
            return entry.provider();
        }

        @Override
        public void close() {
            if (closed.compareAndSet(false, true)) {
                remove(entry);
            }
        }
    }
}
