// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only
// gortex | https://g-world.fun

package xyz.gortex.gmcplugins.core.velocity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.velocitypowered.api.event.proxy.ProxyInitializeEvent;
import com.velocitypowered.api.event.proxy.ProxyShutdownEvent;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.util.ProxyVersion;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.helpers.NOPLogger;

class GCoreVelocityPluginTest {
    @Test
    void forwardsDiagnosticsWithOriginalCause() {
        var received = new ArrayList<List<Object>>();
        var logger = (Logger) Proxy.newProxyInstance(Logger.class.getClassLoader(),
                new Class<?>[] {Logger.class}, (instance, method, args) -> {
                    received.add(List.of(method.getName(), args[0], args[1]));
                    return null;
                });
        var bridge = new VelocityPlatformLogger(logger);
        var cause = new IllegalStateException("test");
        bridge.warn("Предупреждение", cause);
        bridge.error("Ошибка", cause);
        assertEquals(List.of(List.of("warn", "Предупреждение", cause),
                List.of("error", "Ошибка", cause)), received);
    }

    @Test
    void publishesOnlyWhileRuntimeIsActive() {
        var version = new ProxyVersion("Velocity", "PaperMC", "4.3.1-45");
        var proxy = (ProxyServer) Proxy.newProxyInstance(ProxyServer.class.getClassLoader(),
                new Class<?>[] {ProxyServer.class}, (instance, method, args) -> version);
        var plugin = new GCoreVelocityPlugin(proxy, NOPLogger.NOP_LOGGER);
        assertFalse(plugin.api().isPresent());
        plugin.initialize(new ProxyInitializeEvent());
        assertTrue(plugin.api().isPresent());
        plugin.shutdown(new ProxyShutdownEvent());
        assertFalse(plugin.api().isPresent());
    }
}
