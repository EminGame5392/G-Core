// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.runtime.module;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;
import xyz.gortex.gmcplugins.core.runtime.service.MutableServiceRegistry;
import xyz.gortex.gmcplugins.core.service.ServiceKey;

final class ModuleRuntimeTest {
    private static final ServiceKey<Runnable> WORKER =
            ServiceKey.of("gcore", "runtime-worker", Runnable.class);
    private static final ServiceKey<Runnable> LATE_WORKER =
            ServiceKey.of("gcore", "late-worker", Runnable.class);

    @Test
    void startsInGraphOrderAndStopsInReverseOrder() {
        List<String> calls = new ArrayList<String>();
        TestModule first = module("first", calls);
        TestModule second = module("second", calls, required("first"));
        ModuleRuntime runtime = runtime(second, first);

        runtime.start();

        assertEquals(
                Arrays.asList(
                        "first.initialize",
                        "second.initialize",
                        "first.start",
                        "second.start"),
                calls);
        assertEquals(RuntimeState.RUNNING, runtime.state());

        runtime.close();

        assertEquals(
                Arrays.asList(
                        "first.initialize",
                        "second.initialize",
                        "first.start",
                        "second.start",
                        "second.stop",
                        "first.stop"),
                calls);
        assertEquals(RuntimeState.STOPPED, runtime.state());
        assertEquals(ModuleState.STOPPED, status(runtime, "first").state());
        assertEquals(ModuleState.STOPPED, status(runtime, "second").state());
    }

    @Test
    void requiredInitializeFailureClearsAllRegistrationsWithoutStoppingNewModules() {
        List<String> calls = new ArrayList<String>();
        MutableServiceRegistry services = new MutableServiceRegistry();
        Runnable worker = () -> { };
        TestModule first = module("first", calls).register(WORKER, worker);
        TestModule second = module("second", calls, required("first")).failInitialize();
        ModuleRuntime runtime = new ModuleRuntime(Arrays.asList(second, first), services);

        RuntimeStartException exception =
                assertThrows(RuntimeStartException.class, runtime::start);

        assertEquals(RuntimeStartException.INITIALIZE_FAILED, exception.code());
        assertEquals(ModuleId.of("second"), exception.moduleId());
        assertEquals(Arrays.asList("first.initialize", "second.initialize"), calls);
        assertFalse(services.find(WORKER).isPresent());
        assertEquals(RuntimeState.FAILED, runtime.state());
        assertEquals(ModuleState.FAILED, status(runtime, "second").state());
        assertTrue(status(runtime, "second").failureMessage().isPresent());
    }

    @Test
    void requiredStartFailureRollsBackInReverseOrder() {
        List<String> calls = new ArrayList<String>();
        TestModule first = module("first", calls);
        TestModule second = module("second", calls, required("first")).failStart();
        ModuleRuntime runtime = runtime(second, first);

        RuntimeStartException exception =
                assertThrows(RuntimeStartException.class, runtime::start);

        assertEquals(RuntimeStartException.START_FAILED, exception.code());
        assertEquals(ModuleId.of("second"), exception.moduleId());
        assertEquals(
                Arrays.asList(
                        "first.initialize",
                        "second.initialize",
                        "first.start",
                        "second.start",
                        "first.stop"),
                calls);
        assertEquals(RuntimeState.FAILED, runtime.state());

        runtime.close();
        assertEquals(RuntimeState.FAILED, runtime.state());
    }

    @Test
    void rollbackCollectsStopFailuresAsSuppressedExceptions() {
        List<String> calls = new ArrayList<String>();
        TestModule first = module("first", calls).failStop();
        TestModule second = module("second", calls, required("first")).failStart();
        ModuleRuntime runtime = runtime(second, first);

        RuntimeStartException exception =
                assertThrows(RuntimeStartException.class, runtime::start);

        assertEquals(1, exception.getSuppressed().length);
        assertEquals("first.stop failed", exception.getSuppressed()[0].getMessage());
        assertEquals(ModuleState.FAILED, status(runtime, "first").state());
    }

    @Test
    void optionalModuleFailureLeavesIndependentRootRunning() {
        List<String> calls = new ArrayList<String>();
        TestModule metrics = module("metrics", calls).failStart();
        TestModule admin = module("admin", calls, optional("metrics"));
        ModuleRuntime runtime = runtime(admin, metrics);

        runtime.start();

        assertEquals(
                Arrays.asList(
                        "metrics.initialize",
                        "admin.initialize",
                        "metrics.start",
                        "admin.start"),
                calls);
        assertEquals(RuntimeState.DEGRADED, runtime.state());
        assertEquals(ModuleState.FAILED, status(runtime, "metrics").state());
        assertEquals(ModuleState.RUNNING, status(runtime, "admin").state());

        runtime.close();

        assertEquals("admin.stop", calls.get(calls.size() - 1));
    }

    @Test
    void optionalInitializeFailureSkipsItsRequiredDependent() {
        List<String> calls = new ArrayList<String>();
        TestModule collector = module("collector", calls).failInitialize();
        TestModule metrics = module("metrics", calls, required("collector"));
        TestModule admin = module("admin", calls, optional("metrics"));
        ModuleRuntime runtime = runtime(admin, metrics, collector);

        runtime.start();

        assertTrue(calls.contains("collector.initialize"));
        assertFalse(calls.contains("metrics.initialize"));
        assertTrue(calls.contains("admin.start"));
        assertEquals(RuntimeState.DEGRADED, runtime.state());
        runtime.close();
    }

    @Test
    void requiredDependentNeverStartsAfterOptionalBranchDependencyFails() {
        List<String> calls = new ArrayList<String>();
        TestModule collector = module("collector", calls).failStart();
        TestModule metrics = module("metrics", calls, required("collector"));
        TestModule admin = module("admin", calls, optional("metrics"));
        ModuleRuntime runtime = runtime(admin, metrics, collector);

        runtime.start();

        assertTrue(calls.contains("collector.start"));
        assertFalse(calls.contains("metrics.start"));
        assertTrue(calls.contains("admin.start"));
        assertEquals(RuntimeState.DEGRADED, runtime.state());
        assertEquals(ModuleState.FAILED, status(runtime, "collector").state());
        assertEquals(ModuleState.FAILED, status(runtime, "metrics").state());
    }

    @Test
    void startIsSingleUse() {
        ModuleRuntime runtime = runtime(module("single", new ArrayList<String>()));
        runtime.start();

        assertThrows(IllegalStateException.class, runtime::start);

        runtime.close();
        assertThrows(IllegalStateException.class, runtime::start);
    }

    @Test
    void closeBeforeStartIsIdempotentAndNeverStartsModules() {
        List<String> calls = new ArrayList<String>();
        ModuleRuntime runtime = runtime(module("single", calls));

        runtime.close();
        runtime.close();

        assertTrue(calls.isEmpty());
        assertEquals(RuntimeState.STOPPED, runtime.state());
    }

    @Test
    void closeRemovesServicesAndRejectsRegistrationsBeforeModuleStop() {
        List<String> calls = new ArrayList<String>();
        MutableServiceRegistry services = new MutableServiceRegistry();
        Runnable worker = () -> { };
        TestModule module = module("single", calls)
                .register(WORKER, worker)
                .registerDuringStop(LATE_WORKER, () -> { });
        ModuleRuntime runtime = new ModuleRuntime(Collections.singletonList(module), services);
        runtime.start();
        assertSame(worker, services.require(WORKER));

        runtime.close();
        runtime.close();

        assertFalse(services.find(WORKER).isPresent());
        assertFalse(services.find(LATE_WORKER).isPresent());
        assertTrue(module.stopRegistrationRejected());
        assertEquals(1, Collections.frequency(calls, "single.stop"));
    }

    @Test
    void normalShutdownFailureIsVisibleInRuntimeAndModuleState() {
        List<String> calls = new ArrayList<String>();
        ModuleRuntime runtime = runtime(module("single", calls).failStop());
        runtime.start();

        runtime.close();

        assertEquals(RuntimeState.FAILED, runtime.state());
        assertEquals(ModuleState.FAILED, status(runtime, "single").state());
        assertTrue(status(runtime, "single").failureMessage().isPresent());
    }

    @Test
    void statusSnapshotsAreImmutableAndDetachedFromLaterTransitions() {
        ModuleRuntime runtime = runtime(module("single", new ArrayList<String>()));
        List<ModuleStatus> beforeStart = runtime.moduleStatuses();

        assertEquals(ModuleState.NEW, beforeStart.get(0).state());
        assertThrows(UnsupportedOperationException.class, beforeStart::clear);

        runtime.start();

        assertEquals(ModuleState.NEW, beforeStart.get(0).state());
        assertEquals(ModuleState.RUNNING, runtime.moduleStatuses().get(0).state());
        runtime.close();
    }

    private static ModuleRuntime runtime(GCoreModule... modules) {
        return new ModuleRuntime(Arrays.asList(modules), new MutableServiceRegistry());
    }

    private static TestModule module(
            String id, List<String> calls, ModuleDependency... dependencies) {
        return new TestModule(
                ModuleDescriptor.of(
                        ModuleId.of(id),
                        ModuleVersion.parse("1.0.0"),
                        Arrays.asList(dependencies)),
                calls);
    }

    private static ModuleDependency required(String id) {
        return ModuleDependency.required(
                ModuleId.of(id), ModuleVersion.parse("1.0.0"), ModuleVersion.parse("2.0.0"));
    }

    private static ModuleDependency optional(String id) {
        return ModuleDependency.optional(
                ModuleId.of(id), ModuleVersion.parse("1.0.0"), ModuleVersion.parse("2.0.0"));
    }

    private static ModuleStatus status(ModuleRuntime runtime, String id) {
        for (ModuleStatus status : runtime.moduleStatuses()) {
            if (status.moduleId().equals(ModuleId.of(id))) {
                return status;
            }
        }
        throw new AssertionError("Missing module status: " + id);
    }

    private static final class TestModule implements GCoreModule {
        private final ModuleDescriptor descriptor;
        private final List<String> calls;
        private ServiceKey<Runnable> serviceKey;
        private Runnable service;
        private ServiceKey<Runnable> stopServiceKey;
        private Runnable stopService;
        private ModuleContext context;
        private boolean initializeFails;
        private boolean startFails;
        private boolean stopFails;
        private boolean stopRegistrationRejected;

        private TestModule(ModuleDescriptor descriptor, List<String> calls) {
            this.descriptor = descriptor;
            this.calls = calls;
        }

        private TestModule register(ServiceKey<Runnable> key, Runnable value) {
            this.serviceKey = key;
            this.service = value;
            return this;
        }

        private TestModule registerDuringStop(ServiceKey<Runnable> key, Runnable value) {
            this.stopServiceKey = key;
            this.stopService = value;
            return this;
        }

        private TestModule failInitialize() {
            initializeFails = true;
            return this;
        }

        private TestModule failStart() {
            startFails = true;
            return this;
        }

        private TestModule failStop() {
            stopFails = true;
            return this;
        }

        private boolean stopRegistrationRejected() {
            return stopRegistrationRejected;
        }

        @Override
        public ModuleDescriptor descriptor() {
            return descriptor;
        }

        @Override
        public void initialize(ModuleContext context) throws Exception {
            calls.add(descriptor.id() + ".initialize");
            this.context = context;
            if (serviceKey != null) {
                context.register(serviceKey, service);
            }
            if (initializeFails) {
                throw new Exception(descriptor.id() + ".initialize failed");
            }
        }

        @Override
        public void start() throws Exception {
            calls.add(descriptor.id() + ".start");
            if (startFails) {
                throw new Exception(descriptor.id() + ".start failed");
            }
        }

        @Override
        public void stop() throws Exception {
            calls.add(descriptor.id() + ".stop");
            if (stopServiceKey != null) {
                try {
                    context.register(stopServiceKey, stopService);
                } catch (IllegalStateException expected) {
                    stopRegistrationRejected = true;
                }
            }
            if (stopFails) {
                throw new Exception(descriptor.id() + ".stop failed");
            }
        }
    }
}
