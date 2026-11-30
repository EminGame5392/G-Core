// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.platform;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;
import xyz.gortex.gmcplugins.core.GCoreApi;
import xyz.gortex.gmcplugins.core.runtime.module.GCoreModule;
import xyz.gortex.gmcplugins.core.runtime.module.ModuleContext;
import xyz.gortex.gmcplugins.core.runtime.module.ModuleDescriptor;
import xyz.gortex.gmcplugins.core.runtime.module.ModuleId;
import xyz.gortex.gmcplugins.core.runtime.module.ModuleVersion;

final class GCoreBootstrapIntegrationTest {
    @Test
    void publishesApiOnlyForRunningRuntimeAndUnpublishesBeforeShutdown() {
        RecordingPlatform platform = new RecordingPlatform(false);
        GCoreBootstrap bootstrap = new GCoreBootstrap(
                platform.context(), Collections.singletonList(platform.module()));
        assertNull(platform.publishedApi());

        GCoreApi api = bootstrap.start();

        assertSame(api, platform.publishedApi());
        assertSame(api.services(), platform.publishedApi().services());
        assertEquals(1, platform.publishCount());

        bootstrap.close();
        bootstrap.close();

        assertNull(platform.publishedApi());
        assertEquals(
                Arrays.asList(
                        "module.initialize",
                        "module.start",
                        "api.publish",
                        "api.unpublish",
                        "module.stop"),
                platform.events());
    }

    @Test
    void moduleStartupFailureNeverPublishesApi() {
        RecordingPlatform platform = new RecordingPlatform(false);
        GCoreModule module = platform.module(true);
        GCoreBootstrap bootstrap = new GCoreBootstrap(
                platform.context(), Collections.singletonList(module));

        assertThrows(RuntimeException.class, bootstrap::start);

        assertNull(platform.publishedApi());
        assertEquals(0, platform.publishCount());
    }

    @Test
    void publicationFailureRollsBackRunningModulesAndUsesTypedError() {
        RecordingPlatform platform = new RecordingPlatform(true);
        GCoreBootstrap bootstrap = new GCoreBootstrap(
                platform.context(), Collections.singletonList(platform.module()));

        GCoreBootstrapException exception =
                assertThrows(GCoreBootstrapException.class, bootstrap::start);

        assertEquals(GCoreBootstrapException.API_PUBLICATION_FAILED, exception.code());
        assertNull(platform.publishedApi());
        assertEquals(
                Arrays.asList(
                        "module.initialize", "module.start", "api.publish", "module.stop"),
                platform.events());
        assertFalse(platform.errors().isEmpty());
    }

    private static final class RecordingPlatform {
        private final List<String> events = new ArrayList<String>();
        private final List<String> errors = new ArrayList<String>();
        private final boolean publicationFails;
        private GCoreApi publishedApi;
        private int publishCount;

        private RecordingPlatform(boolean publicationFails) {
            this.publicationFails = publicationFails;
        }

        private PlatformContext context() {
            return PlatformContext.of(
                    PlatformIdentity.of("fake", "1.0.0"),
                    new RecordingLogger(errors),
                    api -> {
                        events.add("api.publish");
                        publishCount++;
                        if (publicationFails) {
                            throw new IllegalStateException("publication failed");
                        }
                        publishedApi = api;
                        return () -> {
                            events.add("api.unpublish");
                            publishedApi = null;
                        };
                    });
        }

        private GCoreModule module() {
            return module(false);
        }

        private GCoreModule module(boolean startFails) {
            ModuleDescriptor descriptor = ModuleDescriptor.of(
                    ModuleId.of("platform-test"),
                    ModuleVersion.parse("1.0.0"),
                    Collections.emptyList());
            return new GCoreModule() {
                @Override
                public ModuleDescriptor descriptor() {
                    return descriptor;
                }

                @Override
                public void initialize(ModuleContext context) {
                    assertNull(publishedApi);
                    events.add("module.initialize");
                }

                @Override
                public void start() throws Exception {
                    assertNull(publishedApi);
                    events.add("module.start");
                    if (startFails) {
                        throw new Exception("module start failed");
                    }
                }

                @Override
                public void stop() {
                    assertNull(publishedApi);
                    events.add("module.stop");
                }
            };
        }

        private GCoreApi publishedApi() {
            return publishedApi;
        }

        private int publishCount() {
            return publishCount;
        }

        private List<String> events() {
            return events;
        }

        private List<String> errors() {
            return errors;
        }
    }

    private static final class RecordingLogger implements PlatformLogger {
        private final List<String> errors;

        private RecordingLogger(List<String> errors) {
            this.errors = errors;
        }

        @Override
        public void info(String message) {
        }

        @Override
        public void warn(String message, Throwable cause) {
        }

        @Override
        public void error(String message, Throwable cause) {
            errors.add(message + ": " + cause.getClass().getSimpleName());
        }
    }
}
