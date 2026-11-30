// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.event.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.Test;
import xyz.gortex.gmcplugins.core.event.EventDelivery;
import xyz.gortex.gmcplugins.core.event.EventDispatch;
import xyz.gortex.gmcplugins.core.event.EventScope;
import xyz.gortex.gmcplugins.core.event.EventType;
import xyz.gortex.gmcplugins.core.event.Subscription;
import xyz.gortex.gmcplugins.core.result.GCoreProblem;

class DefaultEventBusTest {
    private static final EventType<String> RAID = EventType.of("gevents", "raid.started", String.class);
    private static final EventType<Integer> SCORE = EventType.of("gevents", "score", Integer.class);

    private final SerialQueueTest.ManualExecutor async = new SerialQueueTest.ManualExecutor();
    private final SerialQueueTest.ManualExecutor global = new SerialQueueTest.ManualExecutor();
    private final List<GCoreProblem> problems = new CopyOnWriteArrayList<GCoreProblem>();
    private long now = 1_000L;

    private DefaultEventBus bus(int capacity) {
        return new DefaultEventBus(DispatchExecutors.of(async, global), capacity, problems::add, () -> now);
    }

    @Test
    void deliversInOrderOnTheChosenExecutorAndNeverOnThePublisher() {
        DefaultEventBus bus = bus(8);
        EventScope funEvents = bus.openScope("funevents");
        EventScope holyEvents = bus.openScope("holyevents");
        List<String> asyncSeen = new ArrayList<String>();
        List<String> globalSeen = new ArrayList<String>();
        funEvents.subscribe(RAID, EventDispatch.ASYNC, asyncSeen::add);
        holyEvents.subscribe(RAID, EventDispatch.GLOBAL, globalSeen::add);

        assertEquals(EventDelivery.of(2, 0), bus.publish(RAID, "a"));
        bus.publish(RAID, "b");
        assertTrue(asyncSeen.isEmpty());
        async.runAll();
        assertEquals(java.util.Arrays.asList("a", "b"), asyncSeen);
        assertTrue(globalSeen.isEmpty());
        global.runAll();
        assertEquals(java.util.Arrays.asList("a", "b"), globalSeen);
        assertEquals(EventDelivery.of(0, 0), bus.publish(SCORE, 1));
        assertEquals("funevents", funEvents.ownerId());
    }

    @Test
    void handlerFailuresAreIsolatedAndDropsAreReportedOncePerInterval() {
        DefaultEventBus bus = bus(1);
        EventScope scope = bus.openScope("gevents");
        List<String> seen = new ArrayList<String>();
        scope.subscribe(RAID, EventDispatch.ASYNC, event -> {
            throw new IllegalStateException("boom " + event);
        });
        scope.subscribe(RAID, EventDispatch.ASYNC, seen::add);

        assertEquals(EventDelivery.of(2, 0), bus.publish(RAID, "a"));
        assertEquals(EventDelivery.of(0, 2), bus.publish(RAID, "b"));
        assertEquals(EventDelivery.of(0, 2), bus.publish(RAID, "c"));
        assertEquals(2, problems.size());
        assertEquals(DefaultEventBus.QUEUE_FULL, problems.get(0).code());
        assertEquals("1", problems.get(0).context().get("count"));
        assertEquals("gevents:raid.started", problems.get(0).context().get("type"));
        now += DropReporter.INTERVAL_MILLIS;
        bus.publish(RAID, "d");
        assertEquals("2", problems.get(2).context().get("count"));

        problems.clear();
        async.runAll();
        assertEquals(java.util.Arrays.asList("a"), seen);
        assertEquals(1, problems.size());
        assertEquals(DefaultEventBus.HANDLER_FAILED, problems.get(0).code());
        assertTrue(problems.get(0).correlationId().isPresent());
        assertEquals("gcore.error.event.handler-failed", problems.get(0).messageKey());
    }

    @Test
    void cancellingAndClosingStopDelivery() {
        DefaultEventBus bus = bus(4);
        EventScope scope = bus.openScope("gevents");
        List<String> seen = new ArrayList<String>();
        Subscription subscription = scope.subscribe(RAID, EventDispatch.ASYNC, seen::add);
        bus.publish(RAID, "queued");
        subscription.close();
        subscription.cancel();
        assertFalse(subscription.active());
        async.runAll();
        assertTrue(seen.isEmpty());
        assertEquals(EventDelivery.of(0, 0), bus.publish(RAID, "after"));

        Subscription other = scope.subscribe(RAID, EventDispatch.ASYNC, seen::add);
        scope.close();
        scope.close();
        assertTrue(scope.closed());
        assertFalse(other.active());
        assertThrows(IllegalStateException.class,
                () -> scope.subscribe(RAID, EventDispatch.ASYNC, seen::add));

        EventScope last = bus.openScope("last");
        Subscription lastSubscription = last.subscribe(SCORE, EventDispatch.GLOBAL, value -> { });
        bus.close();
        bus.close();
        assertTrue(last.closed());
        assertFalse(lastSubscription.active());
        assertEquals(EventDelivery.of(0, 0), bus.publish(SCORE, 1));
        assertThrows(IllegalStateException.class, () -> bus.openScope("again"));
    }

    @Test
    void validatesArguments() {
        DefaultEventBus bus = bus(4);
        assertThrows(IllegalArgumentException.class, () -> bus.openScope("Bad Owner"));
        assertThrows(NullPointerException.class, () -> bus.openScope(null));
        @SuppressWarnings({"unchecked", "rawtypes"})
        EventType<Object> raw = (EventType) RAID;
        assertThrows(IllegalArgumentException.class, () -> bus.publish(raw, 5));
        assertThrows(IllegalArgumentException.class, () -> bus(0));
        assertThrows(IllegalArgumentException.class, () -> bus(DefaultEventBus.MAX_QUEUE_CAPACITY + 1));
        new DefaultEventBus(DispatchExecutors.of(async, global), 4, problems::add).close();
        assertThrows(NullPointerException.class,
                () -> DispatchExecutors.of(async, global).executor(null));
    }

    @Test
    void eventTypesAndDeliveriesAreValues() {
        assertEquals(RAID, EventType.of("gevents", "raid.started", String.class));
        assertNotEquals(RAID, EventType.of("gevents", "raid.started", Object.class));
        assertNotEquals(RAID, SCORE);
        assertEquals("gevents:raid.started", RAID.key());
        assertTrue(RAID.toString().contains("java.lang.String"));
        assertThrows(IllegalArgumentException.class, () -> EventType.of("Bad", "x", String.class));
        assertThrows(IllegalArgumentException.class, () -> EventType.of("ok", "Bad id", String.class));
        assertEquals(EventDelivery.of(1, 2).hashCode(), EventDelivery.of(1, 2).hashCode());
        assertTrue(EventDelivery.of(1, 2).toString().contains("dropped=2"));
        assertThrows(IllegalArgumentException.class, () -> EventDelivery.of(-1, 0));
    }
}
