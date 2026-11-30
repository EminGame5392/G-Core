// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.runtime.service;

import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import xyz.gortex.gmcplugins.core.service.ServiceKey;
import xyz.gortex.gmcplugins.core.service.ServiceRegistry;
import xyz.gortex.gmcplugins.core.service.ServiceUnavailableException;

/**
 * Thread-safe mutable service registry used by the G-Core runtime.
 */
public final class MutableServiceRegistry implements ServiceRegistry {
    private final ConcurrentMap<ServiceKey<?>, Entry<?>> entries =
            new ConcurrentHashMap<ServiceKey<?>, Entry<?>>();

    /**
     * Publishes a service until the returned registration is closed.
     *
     * @param key service key
     * @param service service instance
     * @param <T> exposed service type
     * @return lifetime handle for the registration
     * @throws NullPointerException if {@code key} or {@code service} is {@code null}
     * @throws IllegalArgumentException if the service is not an instance of the key type
     * @throws IllegalStateException if the key is already registered
     */
    public <T> ServiceRegistration register(ServiceKey<T> key, T service) {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(service, "service");
        if (!key.type().isInstance(service)) {
            throw new IllegalArgumentException(
                    "Service is not an instance of " + key.type().getName() + ": " + key);
        }

        Entry<T> entry = new Entry<T>(entries, key, service);
        Entry<?> existing = entries.putIfAbsent(key, entry);
        if (existing != null) {
            throw new IllegalStateException("Service is already registered: " + key);
        }
        return entry;
    }

    @Override
    public <T> Optional<T> find(ServiceKey<T> key) {
        Objects.requireNonNull(key, "key");
        Entry<?> entry = entries.get(key);
        if (entry == null) {
            return Optional.empty();
        }
        return Optional.of(key.type().cast(entry.service()));
    }

    @Override
    public <T> T require(ServiceKey<T> key) {
        Objects.requireNonNull(key, "key");
        Optional<T> service = find(key);
        if (!service.isPresent()) {
            throw new ServiceUnavailableException(key);
        }
        return service.get();
    }

    private static final class Entry<T> implements ServiceRegistration {
        private final ConcurrentMap<ServiceKey<?>, Entry<?>> entries;
        private final ServiceKey<T> key;
        private final T service;

        private Entry(
                ConcurrentMap<ServiceKey<?>, Entry<?>> entries, ServiceKey<T> key, T service) {
            this.entries = entries;
            this.key = key;
            this.service = service;
        }

        private T service() {
            return service;
        }

        @Override
        public boolean active() {
            return entries.get(key) == this;
        }

        @Override
        public void close() {
            entries.remove(key, this);
        }
    }
}
