// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only
// gortex | https://g-world.fun

package xyz.gortex.gmcplugins.core.velocity;

import com.google.inject.Inject;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.proxy.ProxyInitializeEvent;
import com.velocitypowered.api.event.proxy.ProxyShutdownEvent;
import com.velocitypowered.api.proxy.ProxyServer;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import xyz.gortex.gmcplugins.core.GCoreApi;
import xyz.gortex.gmcplugins.core.platform.GCoreBootstrap;
import xyz.gortex.gmcplugins.core.platform.PlatformContext;
import xyz.gortex.gmcplugins.core.platform.PlatformIdentity;

public final class GCoreVelocityPlugin {
    private final GCoreBootstrap bootstrap;
    private volatile GCoreApi api;

    @Inject
    public GCoreVelocityPlugin(ProxyServer proxy, Logger logger) {
        PlatformContext context = PlatformContext.of(
                PlatformIdentity.of("velocity", proxy.getVersion().getVersion()),
                new VelocityPlatformLogger(logger),
                running -> {
                    api = running;
                    return () -> api = null;
                });
        bootstrap = new GCoreBootstrap(context, List.of());
    }

    @Subscribe(priority = Short.MAX_VALUE)
    public void initialize(ProxyInitializeEvent event) {
        bootstrap.start();
    }

    @Subscribe(priority = Short.MIN_VALUE)
    public void shutdown(ProxyShutdownEvent event) {
        bootstrap.close();
    }

    public Optional<GCoreApi> api() {
        return Optional.ofNullable(api);
    }
}
