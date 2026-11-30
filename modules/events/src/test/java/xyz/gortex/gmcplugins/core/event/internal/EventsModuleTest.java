// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.event.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import xyz.gortex.gmcplugins.core.GCoreServiceKeys;
import xyz.gortex.gmcplugins.core.event.EventBus;
import xyz.gortex.gmcplugins.core.event.EventDispatch;
import xyz.gortex.gmcplugins.core.event.EventType;
import xyz.gortex.gmcplugins.core.runtime.module.ModuleRuntime;
import xyz.gortex.gmcplugins.core.runtime.service.MutableServiceRegistry;
import xyz.gortex.gmcplugins.core.scheduler.SchedulerScope;
import xyz.gortex.gmcplugins.core.scheduler.internal.SchedulerModule;
import xyz.gortex.gmcplugins.core.scheduler.spi.BackendScheduleResult;
import xyz.gortex.gmcplugins.core.scheduler.spi.SchedulerBackend;

class EventsModuleTest {
    private static final EventType<String> PING = EventType.of("gtest", "ping", String.class);

    @Test
    void publishesTheBusAndDeliversGlobalEventsThroughTheScheduler() {
        MutableServiceRegistry services = new MutableServiceRegistry();
        AtomicReference<BackendScheduleResult> answer =
                new AtomicReference<BackendScheduleResult>(BackendScheduleResult.accepted(() -> true));
        SchedulerBackend backend = (request, task) -> {
            if (answer.get().status() == BackendScheduleResult.Status.ACCEPTED) {
                task.run();
            }
            return answer.get();
        };
        EventsModule events = new EventsModule(Runnable::run, problem -> { });
        ModuleRuntime runtime = new ModuleRuntime(
                Arrays.asList(new SchedulerModule(backend, problem -> { }), events), services);
        runtime.start();
        EventBus bus = services.find(GCoreServiceKeys.EVENTS).get();
        List<String> seen = new ArrayList<String>();
        bus.openScope("gtest").subscribe(PING, EventDispatch.GLOBAL, seen::add);
        bus.openScope("gtest2").subscribe(PING, EventDispatch.ASYNC, seen::add);
        bus.publish(PING, "x");
        assertEquals(Arrays.asList("x", "x"), seen);

        answer.set(BackendScheduleResult.rejected());
        assertEquals(1, bus.publish(PING, "y").dropped());
        assertThrows(IllegalStateException.class, () -> events.start());

        runtime.close();
        assertFalse(services.find(GCoreServiceKeys.EVENTS).isPresent());
        assertThrows(IllegalStateException.class, () -> bus.openScope("late"));
    }

    @Test
    void globalExecutorRejectsTasksTheSchedulerDidNotAccept() {
        MutableServiceRegistry services = new MutableServiceRegistry();
        ModuleRuntime runtime = new ModuleRuntime(Arrays.asList(new SchedulerModule(
                (request, task) -> BackendScheduleResult.unavailable(), problem -> { })), services);
        runtime.start();
        SchedulerScope scope = services.find(GCoreServiceKeys.SCHEDULER).get().openScope("gtest");
        DispatchExecutors executors = DispatchExecutors.of(Runnable::run, scope);
        assertThrows(RejectedExecutionException.class,
                () -> executors.executor(EventDispatch.GLOBAL).execute(() -> { }));
        boolean[] ran = {false};
        executors.executor(EventDispatch.ASYNC).execute(() -> ran[0] = true);
        assertTrue(ran[0]);
        runtime.close();
    }

    @Test
    void moduleRejectsDoubleInitialization() {
        EventsModule module = new EventsModule(Runnable::run, problem -> { });
        assertThrows(IllegalStateException.class, module::start);
        module.stop();
        assertEquals("g-core-events", module.descriptor().id().value());
    }
}
