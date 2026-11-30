// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.integration;

import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import xyz.gortex.gmcplugins.core.GCoreApi;
import xyz.gortex.gmcplugins.core.GCoreServiceKeys;
import xyz.gortex.gmcplugins.core.config.SecretValue;
import xyz.gortex.gmcplugins.core.event.EventBus;
import xyz.gortex.gmcplugins.core.event.internal.EventsModule;
import xyz.gortex.gmcplugins.core.messaging.MessagingException;
import xyz.gortex.gmcplugins.core.messaging.MessagingService;
import xyz.gortex.gmcplugins.core.messaging.MessagingStatus;
import xyz.gortex.gmcplugins.core.messaging.internal.DefaultMessagingService;
import xyz.gortex.gmcplugins.core.messaging.internal.MessagingModule;
import xyz.gortex.gmcplugins.core.messaging.internal.MessagingSettings;
import xyz.gortex.gmcplugins.core.messaging.spi.MessageTransport;
import xyz.gortex.gmcplugins.core.messaging.spi.TransportListener;
import xyz.gortex.gmcplugins.core.platform.GCoreBootstrap;
import xyz.gortex.gmcplugins.core.platform.PlatformContext;
import xyz.gortex.gmcplugins.core.platform.PlatformIdentity;
import xyz.gortex.gmcplugins.core.platform.PlatformLogger;
import xyz.gortex.gmcplugins.core.result.GCoreProblem;
import xyz.gortex.gmcplugins.core.result.GCoreResult;
import xyz.gortex.gmcplugins.core.scheduler.internal.SchedulerModule;
import xyz.gortex.gmcplugins.core.scheduler.spi.BackendScheduleResult;

/**
 * One simulated server: a G-Core runtime with scheduler, events and messaging, a "main thread"
 * executor for GLOBAL dispatch and an async pool. Servers share an {@link InMemoryBroker}.
 */
final class PhaseFiveHarness implements AutoCloseable {
    final List<GCoreProblem> problems = new CopyOnWriteArrayList<GCoreProblem>();
    final Set<UUID> players = ConcurrentHashMap.newKeySet();
    final ExecutorService mainThread;
    private final ExecutorService async = Executors.newFixedThreadPool(4);
    private final GCoreBootstrap bootstrap;
    private final GCoreApi api;

    PhaseFiveHarness(InMemoryBroker broker, MessagingSettings settings, Map<String, String> secrets) {
        String id = settings.serverId();
        mainThread = Executors.newSingleThreadExecutor(task -> new Thread(task, id + "-main"));
        bootstrap = new GCoreBootstrap(context(id), Arrays.asList(
                new SchedulerModule((request, task) -> {
                    mainThread.execute(task);
                    return BackendScheduleResult.accepted(() -> false);
                }, problems::add),
                new EventsModule(async, problems::add),
                new MessagingModule(() -> CompletableFuture.completedFuture(settings), async, players::contains,
                        (value, password) -> broker.transport(), reference -> secrets.containsKey(reference)
                                ? GCoreResult.success(SecretValue.of(secrets.get(reference).toCharArray()))
                                : GCoreResult.<SecretValue>failure(GCoreProblem.of("CONFIG_SECRET_MISSING", "x")),
                        problems::add)));
        api = bootstrap.start();
    }

    EventBus events() {
        return api.services().require(GCoreServiceKeys.EVENTS);
    }

    MessagingService messaging() {
        return api.services().require(GCoreServiceKeys.MESSAGING);
    }

    @Override
    public void close() throws InterruptedException {
        bootstrap.close();
        async.shutdown();
        mainThread.shutdown();
        async.awaitTermination(5, TimeUnit.SECONDS);
        mainThread.awaitTermination(5, TimeUnit.SECONDS);
    }

    private static PlatformContext context(String id) {
        PlatformLogger logger = new PlatformLogger() {
            @Override
            public void info(String message) {
            }

            @Override
            public void warn(String message, Throwable cause) {
            }

            @Override
            public void error(String message, Throwable cause) {
            }
        };
        return PlatformContext.of(PlatformIdentity.of("phase-5-" + id, "1.0"), logger, api -> () -> { });
    }

    /** Pub/Sub broker shared by the simulated servers; delivers on a broker thread like Redis would. */
    static final class InMemoryBroker implements AutoCloseable {
        private final Map<String, List<TransportListener>> channels =
                new ConcurrentHashMap<String, List<TransportListener>>();
        private final ExecutorService delivery = Executors.newSingleThreadExecutor(
                task -> new Thread(task, "broker"));

        MessageTransport transport() {
            return new MessageTransport() {
                private volatile TransportListener listener;
                private volatile boolean closed;

                @Override
                public void start(List<String> names, TransportListener value) {
                    listener = value;
                    for (String name : names) {
                        channels.computeIfAbsent(name, key -> new CopyOnWriteArrayList<TransportListener>())
                                .add(value);
                    }
                    value.onStatus(MessagingStatus.UP);
                }

                @Override
                public CompletionStage<Void> publish(String channel, String frame) {
                    CompletableFuture<Void> result = new CompletableFuture<Void>();
                    if (closed) {
                        result.completeExceptionally(DefaultMessagingService.error(MessagingException.CLOSED));
                        return result;
                    }
                    delivery.execute(() -> {
                        for (TransportListener subscriber : channels.getOrDefault(channel,
                                new CopyOnWriteArrayList<TransportListener>())) {
                            subscriber.onFrame(channel, frame);
                        }
                    });
                    result.complete(null);
                    return result;
                }

                @Override
                public MessagingStatus status() {
                    return closed ? MessagingStatus.DOWN : MessagingStatus.UP;
                }

                @Override
                public void close(Duration grace) {
                    closed = true;
                    for (List<TransportListener> list : channels.values()) {
                        list.remove(listener);
                    }
                }
            };
        }

        @Override
        public void close() throws InterruptedException {
            delivery.shutdown();
            delivery.awaitTermination(5, TimeUnit.SECONDS);
        }
    }
}
