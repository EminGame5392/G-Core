// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.event.internal;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import java.util.regex.Pattern;
import xyz.gortex.gmcplugins.core.event.EventBus;
import xyz.gortex.gmcplugins.core.event.EventDelivery;
import xyz.gortex.gmcplugins.core.event.EventDispatch;
import xyz.gortex.gmcplugins.core.event.EventHandler;
import xyz.gortex.gmcplugins.core.event.EventScope;
import xyz.gortex.gmcplugins.core.event.EventType;
import xyz.gortex.gmcplugins.core.event.Subscription;
import xyz.gortex.gmcplugins.core.result.GCoreProblem;

/** Local event bus with one bounded ordered queue per subscription. */
public final class DefaultEventBus implements EventBus, AutoCloseable {
    /** Default queue capacity of one subscription. */
    public static final int DEFAULT_QUEUE_CAPACITY = 256;
    /** Upper bound of the queue capacity setting. */
    public static final int MAX_QUEUE_CAPACITY = 10_000;
    public static final String HANDLER_FAILED = "EVENT_HANDLER_FAILED";
    public static final String QUEUE_FULL = "EVENT_QUEUE_FULL";

    static final Pattern OWNER = Pattern.compile("[a-z0-9][a-z0-9._-]{0,63}");

    private final DispatchExecutors executors;
    private final int queueCapacity;
    private final Consumer<GCoreProblem> diagnostics;
    private final LongSupplier clock;
    private final Map<EventType<?>, List<EventSubscription<?>>> subscriptions =
            new ConcurrentHashMap<EventType<?>, List<EventSubscription<?>>>();
    private final Set<Scope> scopes = Collections.newSetFromMap(new ConcurrentHashMap<Scope, Boolean>());
    private final AtomicBoolean closed = new AtomicBoolean();

    public DefaultEventBus(DispatchExecutors executors, int queueCapacity,
            Consumer<GCoreProblem> diagnostics) {
        this(executors, queueCapacity, diagnostics, System::currentTimeMillis);
    }

    DefaultEventBus(DispatchExecutors executors, int queueCapacity,
            Consumer<GCoreProblem> diagnostics, LongSupplier clock) {
        this.executors = Objects.requireNonNull(executors, "executors");
        if (queueCapacity < 1 || queueCapacity > MAX_QUEUE_CAPACITY) {
            throw new IllegalArgumentException("queueCapacity must be 1.." + MAX_QUEUE_CAPACITY);
        }
        this.queueCapacity = queueCapacity;
        this.diagnostics = Objects.requireNonNull(diagnostics, "diagnostics");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public EventScope openScope(String ownerId) {
        String owner = requireOwner(ownerId);
        if (closed.get()) {
            throw new IllegalStateException("Event bus is closed");
        }
        Scope scope = new Scope(owner);
        scopes.add(scope);
        if (closed.get()) {
            scope.close();
            throw new IllegalStateException("Event bus is closed");
        }
        return scope;
    }

    @Override
    public <E> EventDelivery publish(EventType<E> type, E event) {
        Objects.requireNonNull(type, "type");
        if (!type.type().isInstance(Objects.requireNonNull(event, "event"))) {
            throw new IllegalArgumentException("event is not a " + type.type().getName());
        }
        if (closed.get()) {
            return EventDelivery.of(0, 0);
        }
        List<EventSubscription<?>> targets = subscriptions.get(type);
        if (targets == null) {
            return EventDelivery.of(0, 0);
        }
        int accepted = 0;
        int dropped = 0;
        for (EventSubscription<?> subscription : targets) {
            if (subscription.offer(event)) {
                accepted++;
            } else if (subscription.active()) {
                dropped++;
            }
        }
        return EventDelivery.of(accepted, dropped);
    }

    /** Cancels every scope; queued events are discarded. */
    @Override
    public void close() {
        if (closed.compareAndSet(false, true)) {
            for (Scope scope : scopes) {
                scope.close();
            }
        }
    }

    static String requireOwner(String ownerId) {
        Objects.requireNonNull(ownerId, "ownerId");
        if (!OWNER.matcher(ownerId).matches()) {
            throw new IllegalArgumentException("ownerId is invalid");
        }
        return ownerId;
    }

    private void remove(EventSubscription<?> subscription) {
        List<EventSubscription<?>> list = subscriptions.get(subscription.type);
        if (list != null) {
            list.remove(subscription);
        }
    }

    private final class Scope implements EventScope {
        private final String owner;
        private final Set<EventSubscription<?>> owned =
                Collections.newSetFromMap(new ConcurrentHashMap<EventSubscription<?>, Boolean>());
        private final AtomicBoolean scopeClosed = new AtomicBoolean();

        private Scope(String owner) {
            this.owner = owner;
        }

        @Override
        public String ownerId() {
            return owner;
        }

        @Override
        public <E> Subscription subscribe(
                EventType<E> type, EventDispatch dispatch, EventHandler<E> handler) {
            Objects.requireNonNull(type, "type");
            Objects.requireNonNull(handler, "handler");
            if (scopeClosed.get()) {
                throw new IllegalStateException("Event scope is closed");
            }
            EventSubscription<E> subscription = new EventSubscription<E>(
                    this, type, new SerialQueue(queueCapacity, executors.executor(dispatch)), handler);
            owned.add(subscription);
            subscriptions.computeIfAbsent(type, ignored -> new CopyOnWriteArrayList<EventSubscription<?>>())
                    .add(subscription);
            if (scopeClosed.get()) {
                subscription.cancel();
                throw new IllegalStateException("Event scope is closed");
            }
            return subscription;
        }

        @Override
        public boolean closed() {
            return scopeClosed.get();
        }

        @Override
        public void close() {
            if (scopeClosed.compareAndSet(false, true)) {
                for (EventSubscription<?> subscription : owned) {
                    subscription.cancel();
                }
                scopes.remove(this);
            }
        }
    }

    private final class EventSubscription<E> implements Subscription {
        private final Scope scope;
        private final EventType<E> type;
        private final SerialQueue queue;
        private final EventHandler<E> handler;
        private final DropReporter drops;

        private EventSubscription(Scope scope, EventType<E> type, SerialQueue queue, EventHandler<E> handler) {
            this.scope = scope;
            this.type = type;
            this.queue = queue;
            this.handler = handler;
            this.drops = new DropReporter(problem(QUEUE_FULL), diagnostics, clock,
                    DropReporter.INTERVAL_MILLIS);
        }

        boolean offer(Object event) {
            E typed = type.type().cast(event);
            if (queue.offer(() -> deliver(typed))) {
                return true;
            }
            if (!queue.closed()) {
                drops.record();
            }
            return false;
        }

        private void deliver(E event) {
            if (queue.closed()) {
                return;
            }
            try {
                handler.handle(event);
            } catch (Exception | LinkageError failure) {
                diagnostics.accept(problem(HANDLER_FAILED)
                        .withCorrelationId(UUID.randomUUID().toString()));
            }
        }

        private GCoreProblem problem(String code) {
            Map<String, String> context = new LinkedHashMap<String, String>();
            context.put("owner", scope.owner);
            context.put("type", type.key());
            return GCoreProblem.of(code, "gcore.error.event."
                    + (QUEUE_FULL.equals(code) ? "queue-full" : "handler-failed")).withContext(context);
        }

        @Override
        public boolean active() {
            return !queue.closed();
        }

        @Override
        public void cancel() {
            if (!queue.closed()) {
                queue.close();
                remove(this);
                scope.owned.remove(this);
            }
        }
    }
}
