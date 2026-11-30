// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.platform;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import xyz.gortex.gmcplugins.core.GCoreApi;
import xyz.gortex.gmcplugins.core.runtime.RuntimeGCoreApi;
import xyz.gortex.gmcplugins.core.runtime.module.GCoreModule;
import xyz.gortex.gmcplugins.core.runtime.module.ModuleRuntime;
import xyz.gortex.gmcplugins.core.runtime.service.MutableServiceRegistry;

/**
 * Owns the G-Core runtime and its platform API publication lifetime.
 */
public final class GCoreBootstrap implements AutoCloseable {
    private final PlatformContext context;
    private final List<GCoreModule> modules;
    private State state = State.NEW;
    private ModuleRuntime runtime;
    private AutoCloseable publication;

    /**
     * Creates a platform bootstrap.
     *
     * @param context platform capabilities
     * @param modules runtime modules
     */
    public GCoreBootstrap(
            PlatformContext context, Collection<? extends GCoreModule> modules) {
        this.context = Objects.requireNonNull(context, "context");
        Objects.requireNonNull(modules, "modules");
        List<GCoreModule> copy = new ArrayList<GCoreModule>(modules.size());
        for (GCoreModule module : modules) {
            copy.add(Objects.requireNonNull(module, "module"));
        }
        this.modules = Collections.unmodifiableList(copy);
    }

    /**
     * Starts the runtime and publishes its API exactly once.
     *
     * @return published G-Core API
     * @throws IllegalStateException if this bootstrap is not new
     * @throws GCoreBootstrapException if API publication fails
     */
    public synchronized GCoreApi start() {
        if (state != State.NEW) {
            throw new IllegalStateException("Bootstrap cannot start from state " + state);
        }
        state = State.STARTING;

        MutableServiceRegistry services = new MutableServiceRegistry();
        runtime = new ModuleRuntime(modules, services);
        try {
            runtime.start();
        } catch (RuntimeException failure) {
            state = State.FAILED;
            context.logger().error("G-Core module runtime failed to start", failure);
            throw failure;
        }

        GCoreApi api = new RuntimeGCoreApi(services);
        try {
            publication = Objects.requireNonNull(
                    context.servicePublisher().publish(api), "publication");
        } catch (RuntimeException failure) {
            runtime.close();
            state = State.FAILED;
            context.logger().error("G-Core API publication failed", failure);
            throw new GCoreBootstrapException(
                    GCoreBootstrapException.API_PUBLICATION_FAILED, failure);
        }

        state = State.RUNNING;
        context.logger().info("G-Core started on " + context.identity());
        return api;
    }

    /**
     * Unpublishes the API before stopping runtime modules.
     */
    @Override
    public synchronized void close() {
        if (state == State.CLOSED || state == State.CLOSING) {
            return;
        }
        state = State.CLOSING;

        if (publication != null) {
            try {
                publication.close();
            } catch (Exception failure) {
                context.logger().error("G-Core API unpublication failed", failure);
            } finally {
                publication = null;
            }
        }
        if (runtime != null) {
            runtime.close();
        }

        state = State.CLOSED;
        context.logger().info("G-Core stopped on " + context.identity());
    }

    private enum State {
        NEW,
        STARTING,
        RUNNING,
        CLOSING,
        CLOSED,
        FAILED
    }
}
