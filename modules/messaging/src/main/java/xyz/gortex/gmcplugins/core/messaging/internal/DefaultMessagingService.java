// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.messaging.internal;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import xyz.gortex.gmcplugins.core.config.SecretValue;
import xyz.gortex.gmcplugins.core.event.EventDispatch;
import xyz.gortex.gmcplugins.core.event.Subscription;
import xyz.gortex.gmcplugins.core.event.internal.DispatchExecutors;
import xyz.gortex.gmcplugins.core.event.internal.DropReporter;
import xyz.gortex.gmcplugins.core.event.internal.SerialQueue;
import xyz.gortex.gmcplugins.core.messaging.MessageContext;
import xyz.gortex.gmcplugins.core.messaging.MessageHandler;
import xyz.gortex.gmcplugins.core.messaging.MessageResponder;
import xyz.gortex.gmcplugins.core.messaging.MessageTarget;
import xyz.gortex.gmcplugins.core.messaging.MessageType;
import xyz.gortex.gmcplugins.core.messaging.MessagingException;
import xyz.gortex.gmcplugins.core.messaging.MessagingScope;
import xyz.gortex.gmcplugins.core.messaging.MessagingService;
import xyz.gortex.gmcplugins.core.messaging.MessagingStatus;
import xyz.gortex.gmcplugins.core.messaging.spi.MessageTransport;
import xyz.gortex.gmcplugins.core.messaging.spi.PlayerPresence;
import xyz.gortex.gmcplugins.core.messaging.spi.TransportListener;
import xyz.gortex.gmcplugins.core.result.GCoreProblem;
import xyz.gortex.gmcplugins.core.result.GCoreResult;

/**
 * Messaging runtime: envelope v1, HMAC frames, replay and rate protection, bounded queues and
 * request/response. Inbound frames are processed on one serial queue of the async executor;
 * handlers run on their own bounded queues.
 */
public final class DefaultMessagingService implements MessagingService, AutoCloseable {
    public static final String FRAME_REJECTED = "MSG_FRAME_REJECTED";
    public static final String CONFIG_INVALID = "MSG_CONFIG_INVALID";
    public static final String HANDLER_FAILED = "MSG_HANDLER_FAILED";
    public static final String QUEUE_FULL_DIAGNOSTIC = "MSG_SUBSCRIPTION_QUEUE_FULL";
    public static final String INBOUND_FULL = "MSG_INBOUND_FULL";
    public static final String REPLY_FAILED = "MSG_REPLY_FAILED";
    public static final String TRANSPORT_STATUS = "MSG_TRANSPORT_STATUS";
    /** Capacity of the inbound frame queue. */
    static final int INBOUND_QUEUE = 1024;
    static final Duration CLOSE_GRACE = Duration.ofSeconds(2);

    private static final Set<String> REMOTE_CODES = new HashSet<String>(Arrays.asList(
            MessagingException.NO_RESPONDER, MessagingException.REJECTED,
            MessagingException.REMOTE_FAILED, MessagingException.FORMAT));

    private final DispatchExecutors executors;
    private final Executor async;
    private final PlayerPresence presence;
    private final TransportFactory transports;
    private final SecretLookup secrets;
    private final Consumer<GCoreProblem> diagnostics;
    private final LongSupplier clock;
    private final ScheduledThreadPoolExecutor timer;
    private final Map<String, List<Listener<?>>> listeners = new ConcurrentHashMap<String, List<Listener<?>>>();
    private final Map<String, Responder<?, ?>> responders = new ConcurrentHashMap<String, Responder<?, ?>>();
    private final Map<UUID, Pending<?>> pending = new ConcurrentHashMap<UUID, Pending<?>>();
    private final Map<String, AtomicInteger> pendingPerServer = new ConcurrentHashMap<String, AtomicInteger>();
    private final Set<Scope> scopes = Collections.newSetFromMap(new ConcurrentHashMap<Scope, Boolean>());
    private final Map<String, DropReporter> rejections = new ConcurrentHashMap<String, DropReporter>();
    private final AtomicBoolean closed = new AtomicBoolean();
    private volatile Active active;

    public DefaultMessagingService(DispatchExecutors executors, Executor async, PlayerPresence presence,
            TransportFactory transports, SecretLookup secrets, Consumer<GCoreProblem> diagnostics) {
        this(executors, async, presence, transports, secrets, diagnostics, System::currentTimeMillis);
    }

    DefaultMessagingService(DispatchExecutors executors, Executor async, PlayerPresence presence,
            TransportFactory transports, SecretLookup secrets, Consumer<GCoreProblem> diagnostics,
            LongSupplier clock) {
        this.executors = Objects.requireNonNull(executors, "executors");
        this.async = Objects.requireNonNull(async, "async");
        this.presence = Objects.requireNonNull(presence, "presence");
        this.transports = Objects.requireNonNull(transports, "transports");
        this.secrets = Objects.requireNonNull(secrets, "secrets");
        this.diagnostics = Objects.requireNonNull(diagnostics, "diagnostics");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.timer = new ScheduledThreadPoolExecutor(1, task -> {
            Thread thread = new Thread(task, "gcore-messaging-timer");
            thread.setDaemon(true);
            return thread;
        });
        this.timer.setRemoveOnCancelPolicy(true);
    }

    /**
     * Applies the loaded settings once. Invalid secrets leave the service {@code DOWN} with a
     * {@code MSG_CONFIG_INVALID} diagnostic.
     *
     * @param settings validated settings
     * @return whether the service became active
     */
    public synchronized boolean activate(MessagingSettings settings) {
        Objects.requireNonNull(settings, "settings");
        if (closed.get() || active != null) {
            return false;
        }
        FrameCodec codec = null;
        MessageTransport transport = null;
        if (settings.transport() == MessagingSettings.Transport.REDIS) {
            char[] current = null;
            char[] previous = null;
            try {
                current = secret(settings.secretReference(), "secret");
                if (current == null || FrameCodec.utf8Length(current) < MessagingSettings.MIN_SECRET_BYTES) {
                    return configInvalid("secret-length");
                }
                previous = secret(settings.previousSecretReference(), "previous-secret");
                if (previous != null && FrameCodec.utf8Length(previous) < MessagingSettings.MIN_SECRET_BYTES) {
                    return configInvalid("previous-secret-length");
                }
                codec = FrameCodec.of(current, previous);
                Optional<SecretValue> password = settings.redis().passwordReference().isEmpty()
                        ? Optional.<SecretValue>empty()
                        : Optional.of(resolve(settings.redis().passwordReference(), "redis-password"));
                transport = transports.create(settings, password);
            } catch (ConfigFailure failure) {
                return configInvalid(failure.reason);
            } catch (RuntimeException failure) {
                return configInvalid("transport");
            } finally {
                wipe(current);
                wipe(previous);
            }
        }
        long retention = settings.clockWindow().toMillis() * 2;
        Active candidate = new Active(settings, codec, transport,
                new ReplayCache(ReplayCache.DEFAULT_CAPACITY, retention, clock),
                SourceRateLimiter.standard(clock), new SerialQueue(INBOUND_QUEUE, async));
        active = candidate;
        if (transport != null) {
            transport.start(Arrays.asList(candidate.allChannel, candidate.selfChannel), candidate);
        }
        return true;
    }

    @Override
    public Optional<String> serverId() {
        Active current = active;
        return current == null ? Optional.<String>empty() : Optional.of(current.settings.serverId());
    }

    @Override
    public MessagingStatus status() {
        Active current = active;
        if (current == null || closed.get()) {
            return MessagingStatus.DOWN;
        }
        return current.transport == null ? MessagingStatus.LOCAL_ONLY : current.transport.status();
    }

    @Override
    public MessagingScope openScope(String ownerId) {
        String owner = requireOwner(ownerId);
        if (closed.get()) {
            throw new IllegalStateException("Messaging service is closed");
        }
        Scope scope = new Scope(owner);
        scopes.add(scope);
        if (closed.get()) {
            scope.close();
            throw new IllegalStateException("Messaging service is closed");
        }
        return scope;
    }

    /** Fails pending requests, cancels scopes and closes the transport. */
    @Override
    public void close() {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        for (Scope scope : scopes) {
            scope.close();
        }
        for (UUID id : new ArrayList<UUID>(pending.keySet())) {
            finish(id, null, error(MessagingException.CLOSED));
        }
        Active current;
        synchronized (this) {
            current = active;
        }
        if (current != null) {
            current.inbound.close();
            if (current.transport != null) {
                try {
                    current.transport.close(CLOSE_GRACE);
                } catch (RuntimeException failure) {
                    diagnostics.accept(problem(CONFIG_INVALID, "reason", "transport-close"));
                }
            }
        }
        timer.shutdownNow();
    }

    static String requireOwner(String ownerId) {
        Objects.requireNonNull(ownerId, "ownerId");
        if (!ownerId.matches("[a-z0-9][a-z0-9._-]{0,63}")) {
            throw new IllegalArgumentException("ownerId is invalid");
        }
        return ownerId;
    }

    // ---------------------------------------------------------------- outbound

    private <T> CompletionStage<Void> send(Scope scope, MessageTarget target, MessageType<T> type, T payload) {
        Objects.requireNonNull(target, "target");
        Objects.requireNonNull(type, "type");
        try {
            Active current = ready(scope);
            JsonObject body = encodePayload(current, type, payload);
            long now = clock.getAsLong();
            Envelope envelope = new Envelope(UUID.randomUUID(), null, Envelope.Kind.EVENT,
                    current.settings.network(), current.settings.serverId(), target, type.key(), now,
                    current.settings.clockWindow().toMillis(), body);
            String self = current.settings.serverId();
            boolean remoteServer = target.kind() == MessageTarget.Kind.SERVER
                    && !self.equals(target.serverId().get());
            if (remoteServer && current.transport == null) {
                throw error(MessagingException.UNAVAILABLE);
            }
            String frame = frame(current, envelope);
            boolean local = target.kind() == MessageTarget.Kind.BROADCAST
                    || (target.kind() == MessageTarget.Kind.SERVER && !remoteServer)
                    || (target.kind() == MessageTarget.Kind.PLAYER && presence.isOnline(target.playerId().get()));
            if (local) {
                dispatchLocal(current, envelope);
            }
            if (current.transport == null || (target.kind() == MessageTarget.Kind.SERVER && !remoteServer)) {
                return CompletableFuture.completedFuture(null);
            }
            String channel = remoteServer ? current.channel(target.serverId().get()) : current.allChannel;
            return current.transport.publish(channel, frame);
        } catch (MessagingException failure) {
            return failed(failure);
        }
    }

    private <Q, R> CompletionStage<R> request(Scope scope, String serverId, MessageType<Q> requestType,
            Q payload, MessageType<R> responseType, Duration timeout) {
        MessageTarget target = MessageTarget.server(serverId);
        Objects.requireNonNull(requestType, "request");
        Objects.requireNonNull(responseType, "response");
        if (timeout != null && (timeout.isNegative() || timeout.isZero()
                || timeout.compareTo(MessagingSettings.MAX_REQUEST_TIMEOUT) > 0)) {
            throw new IllegalArgumentException("timeout must be positive and at most "
                    + MessagingSettings.MAX_REQUEST_TIMEOUT);
        }
        try {
            Active current = ready(scope);
            String self = current.settings.serverId();
            boolean remote = !self.equals(serverId);
            if (remote && current.transport == null) {
                throw error(MessagingException.UNAVAILABLE);
            }
            Duration deadline = timeout == null ? current.settings.requestTimeout() : timeout;
            JsonObject body = encodePayload(current, requestType, payload);
            Envelope envelope = new Envelope(UUID.randomUUID(), null, Envelope.Kind.REQUEST,
                    current.settings.network(), self, target, requestType.key(), clock.getAsLong(),
                    deadline.toMillis(), body);
            String frame = frame(current, envelope);
            Pending<R> request = register(current, scope, envelope.id, serverId, responseType, deadline);
            if (remote) {
                current.transport.publish(current.channel(serverId), frame).whenComplete((ignored, failure) -> {
                    if (failure != null) {
                        finish(envelope.id, null, unwrap(failure));
                    }
                });
            } else {
                dispatchLocal(current, envelope);
            }
            return request.future;
        } catch (MessagingException failure) {
            return failed(failure);
        }
    }

    private <R> Pending<R> register(Active current, Scope scope, UUID id, String serverId,
            MessageType<R> responseType, Duration deadline) {
        AtomicInteger count = pendingPerServer.computeIfAbsent(serverId, ignored -> new AtomicInteger());
        if (count.incrementAndGet() > current.settings.pendingRequests()) {
            count.decrementAndGet();
            throw error(MessagingException.QUEUE_FULL);
        }
        Pending<R> request = new Pending<R>(scope, serverId, responseType);
        pending.put(id, request);
        scope.requests.add(id);
        try {
            request.timeout = timer.schedule(() -> finish(id, null, error(MessagingException.TIMEOUT)),
                    deadline.toMillis(), TimeUnit.MILLISECONDS);
        } catch (RejectedExecutionException stopped) {
            finish(id, null, error(MessagingException.CLOSED));
        }
        return request;
    }

    private <T> JsonObject encodePayload(Active current, MessageType<T> type, T payload) {
        String text;
        try {
            text = type.codec().encode(Objects.requireNonNull(payload, "payload"));
        } catch (Exception | LinkageError failure) {
            throw error(MessagingException.FORMAT);
        }
        if (text == null || text.length() > current.settings.maxFrameBytes()) {
            throw error(text == null ? MessagingException.FORMAT : MessagingException.TOO_LARGE);
        }
        try {
            return BoundedJson.parseObject(text, current.settings.maxDepth());
        } catch (IllegalArgumentException invalid) {
            throw error(MessagingException.FORMAT);
        }
    }

    private String frame(Active current, Envelope envelope) {
        byte[] body = envelope.toBytes();
        if (current.codec == null) {
            if (body.length > current.settings.maxFrameBytes()) {
                throw error(MessagingException.TOO_LARGE);
            }
            return null;
        }
        String frame = current.codec.encode(body);
        if (frame.length() > current.settings.maxFrameBytes()) {
            throw error(MessagingException.TOO_LARGE);
        }
        return frame;
    }

    private Active ready(Scope scope) {
        if (scope.closed.get() || closed.get()) {
            throw error(MessagingException.CLOSED);
        }
        Active current = active;
        if (current == null) {
            throw error(MessagingException.UNAVAILABLE);
        }
        return current;
    }

    // ---------------------------------------------------------------- inbound

    private void receive(Active current, String frame) {
        MessagingSettings settings = current.settings;
        if (frame.length() > settings.maxFrameBytes()) {
            reject("size");
            return;
        }
        Optional<byte[]> body = current.codec.decode(frame);
        if (!body.isPresent()) {
            reject("signature");
            return;
        }
        Envelope envelope;
        try {
            envelope = Envelope.parse(body.get(), settings.maxDepth());
        } catch (IllegalArgumentException malformed) {
            reject("format");
            return;
        }
        if (!settings.network().equals(envelope.network)) {
            reject("network");
            return;
        }
        if (settings.serverId().equals(envelope.source)) {
            return; // own broadcast echoed by the transport; delivered locally already
        }
        long now = clock.getAsLong();
        long window = settings.clockWindow().toMillis();
        if (Math.abs(now - envelope.timestamp) > window || envelope.ttl < 1
                || envelope.ttl > MessagingSettings.MAX_REQUEST_TIMEOUT.toMillis()
                || now > envelope.timestamp + envelope.ttl) {
            reject("clock");
            return;
        }
        ReplayCache.Result replay = current.replay.add(envelope.id);
        if (replay != ReplayCache.Result.ACCEPTED) {
            reject(replay == ReplayCache.Result.DUPLICATE ? "replay" : "replay-full");
            return;
        }
        MessageTarget target = envelope.target;
        if (target.kind() == MessageTarget.Kind.SERVER && !settings.serverId().equals(target.serverId().get())) {
            reject("target");
            return;
        }
        if (target.kind() == MessageTarget.Kind.PLAYER
                && (envelope.kind != Envelope.Kind.EVENT || !presence.isOnline(target.playerId().get()))) {
            return; // the player is on another server
        }
        if (!current.limiter.tryAcquire(envelope.source)) {
            reject("rate");
            return;
        }
        dispatch(current, envelope, false);
    }

    private void dispatchLocal(Active current, Envelope envelope) {
        dispatch(current, envelope, true);
    }

    private void dispatch(Active current, Envelope envelope, boolean local) {
        switch (envelope.kind) {
            case EVENT:
                deliverEvent(envelope, local);
                break;
            case REQUEST:
                deliverRequest(current, envelope);
                break;
            default:
                deliverResponse(envelope);
                break;
        }
    }

    private void deliverEvent(Envelope envelope, boolean local) {
        List<Listener<?>> targets = listeners.get(envelope.type);
        if (targets == null || targets.isEmpty()) {
            // A broadcast or player event is normal traffic for servers without listeners;
            // only an event addressed to this server names a type it should know.
            if (!local && envelope.target.kind() == MessageTarget.Kind.SERVER) {
                reject("type");
            }
            return;
        }
        MessageContext context = context(envelope);
        String json = envelope.payload.toString();
        for (Listener<?> listener : targets) {
            listener.offer(context, json);
        }
    }

    private void deliverRequest(Active current, Envelope request) {
        Responder<?, ?> responder = responders.get(request.type);
        if (responder == null) {
            replyError(current, request, MessagingException.NO_RESPONDER);
            return;
        }
        responder.offer(current, request);
    }

    private void deliverResponse(Envelope response) {
        Pending<?> request = pending.get(response.correlation);
        if (request == null || !request.serverId.equals(response.source)) {
            return; // late, unknown or answered by another server
        }
        if (response.kind == Envelope.Kind.ERROR) {
            JsonElement code = response.payload.get("code");
            String value = code != null && code.isJsonPrimitive() ? code.getAsString() : "";
            finish(response.correlation, null,
                    error(REMOTE_CODES.contains(value) ? value : MessagingException.REMOTE_FAILED));
            return;
        }
        if (!request.responseType.key().equals(response.type)) {
            finish(response.correlation, null, error(MessagingException.FORMAT));
            return;
        }
        request.completeFrom(response.correlation, response.payload.toString());
    }

    private void reply(Active current, Envelope request, Envelope.Kind kind, String type, JsonObject payload) {
        long now = clock.getAsLong();
        long remaining = request.timestamp + request.ttl - now;
        if (remaining < 1 || closed.get()) {
            return;
        }
        Envelope response = new Envelope(UUID.randomUUID(), request.id, kind, current.settings.network(),
                current.settings.serverId(), MessageTarget.server(request.source), type, now, remaining, payload);
        try {
            String frame = frame(current, response);
            if (request.source.equals(current.settings.serverId())) {
                dispatchLocal(current, response);
            } else {
                current.transport.publish(current.channel(request.source), frame);
            }
        } catch (MessagingException failure) {
            if (kind == Envelope.Kind.RESPONSE) {
                replyError(current, request, MessagingException.REMOTE_FAILED);
            } else {
                diagnostics.accept(problem(REPLY_FAILED, "reason", failure.code()));
            }
        }
    }

    private void replyError(Active current, Envelope request, String code) {
        JsonObject payload = new JsonObject();
        payload.addProperty("code", code);
        reply(current, request, Envelope.Kind.ERROR, request.type, payload);
    }

    private void finish(UUID id, Object value, MessagingException failure) {
        Pending<?> request = pending.remove(id);
        if (request == null) {
            return;
        }
        AtomicInteger count = pendingPerServer.get(request.serverId);
        if (count != null) {
            count.decrementAndGet();
        }
        request.scope.requests.remove(id);
        if (request.timeout != null) {
            request.timeout.cancel(false);
        }
        request.complete(value, failure);
    }

    private void reject(String reason) {
        rejections.computeIfAbsent(reason, key -> new DropReporter(
                problem(FRAME_REJECTED, "reason", key), diagnostics, clock, DropReporter.INTERVAL_MILLIS))
                .record();
    }

    private boolean configInvalid(String reason) {
        diagnostics.accept(problem(CONFIG_INVALID, "reason", reason));
        return false;
    }

    private char[] secret(String reference, String reason) {
        return reference.isEmpty() ? null : resolve(reference, reason).reveal();
    }

    private SecretValue resolve(String reference, String reason) {
        GCoreResult<SecretValue> result = secrets.resolve(reference);
        if (!result.isSuccess()) {
            throw new ConfigFailure(reason);
        }
        return result.value().get();
    }

    private static void wipe(char[] value) {
        if (value != null) {
            Arrays.fill(value, '\0');
        }
    }

    private static MessageContext context(Envelope envelope) {
        return MessageContext.of(envelope.id, envelope.source, envelope.timestamp, envelope.target);
    }

    private void completeAsync(Runnable completion) {
        try {
            async.execute(completion);
        } catch (RejectedExecutionException stopped) {
            completion.run();
        }
    }

    /**
     * Creates the exception for a {@link MessagingException} code; used by transports.
     *
     * @param code {@code MSG_*} code
     * @return exception with a localized message key
     */
    public static MessagingException error(String code) {
        return new MessagingException(GCoreProblem.of(code,
                "gcore.error.messaging." + code.substring(4).toLowerCase(java.util.Locale.ROOT).replace('_', '-')),
                null);
    }

    private static MessagingException unwrap(Throwable failure) {
        Throwable cause = failure instanceof java.util.concurrent.CompletionException && failure.getCause() != null
                ? failure.getCause() : failure;
        return cause instanceof MessagingException ? (MessagingException) cause
                : error(MessagingException.UNAVAILABLE);
    }

    private static <T> CompletionStage<T> failed(MessagingException failure) {
        CompletableFuture<T> future = new CompletableFuture<T>();
        future.completeExceptionally(failure);
        return future;
    }

    private static GCoreProblem problem(String code, String... pairs) {
        Map<String, String> context = new LinkedHashMap<String, String>();
        for (int index = 0; index + 1 < pairs.length; index += 2) {
            context.put(pairs[index], pairs[index + 1]);
        }
        return GCoreProblem.of(code, "gcore.error.messaging.diagnostic").withContext(context);
    }

    private static final class ConfigFailure extends RuntimeException {
        private static final long serialVersionUID = 1L;
        private final String reason;

        private ConfigFailure(String reason) {
            super(reason, null, false, false);
            this.reason = reason;
        }
    }

    // ---------------------------------------------------------------- state

    private final class Active implements TransportListener {
        private final MessagingSettings settings;
        private final FrameCodec codec;
        private final MessageTransport transport;
        private final ReplayCache replay;
        private final SourceRateLimiter limiter;
        private final SerialQueue inbound;
        private final String allChannel;
        private final String selfChannel;
        private final DropReporter inboundDrops;
        private final Map<MessagingStatus, DropReporter> statusReports =
                new ConcurrentHashMap<MessagingStatus, DropReporter>();

        private Active(MessagingSettings settings, FrameCodec codec, MessageTransport transport,
                ReplayCache replay, SourceRateLimiter limiter, SerialQueue inbound) {
            this.settings = settings;
            this.codec = codec;
            this.transport = transport;
            this.replay = replay;
            this.limiter = limiter;
            this.inbound = inbound;
            this.allChannel = "gcore:" + settings.network() + ":all";
            this.selfChannel = channel(settings.serverId());
            this.inboundDrops = new DropReporter(problem(INBOUND_FULL), diagnostics, clock,
                    DropReporter.INTERVAL_MILLIS);
        }

        private String channel(String serverId) {
            return "gcore:" + settings.network() + ":server:" + serverId;
        }

        @Override
        public void onFrame(String channel, String frame) {
            if (frame == null || !inbound.offer(() -> receive(this, frame))) {
                if (!inbound.closed()) {
                    inboundDrops.record();
                }
            }
        }

        @Override
        public void onStatus(MessagingStatus status) {
            // status() reads the transport directly; losses of the network are reported at most once a minute.
            if (status != MessagingStatus.UP && status != null) {
                statusReports.computeIfAbsent(status, key -> new DropReporter(
                        problem(TRANSPORT_STATUS, "status", key.name().toLowerCase(java.util.Locale.ROOT)),
                        diagnostics, clock, DropReporter.INTERVAL_MILLIS)).record();
            }
        }
    }

    private final class Pending<R> {
        private final Scope scope;
        private final String serverId;
        private final MessageType<R> responseType;
        private final CompletableFuture<R> future = new CompletableFuture<R>();
        private volatile ScheduledFuture<?> timeout;

        private Pending(Scope scope, String serverId, MessageType<R> responseType) {
            this.scope = scope;
            this.serverId = serverId;
            this.responseType = responseType;
        }

        private void completeFrom(UUID id, String json) {
            R value;
            try {
                value = responseType.codec().decode(json);
            } catch (Exception | LinkageError failure) {
                finish(id, null, error(MessagingException.FORMAT));
                return;
            }
            finish(id, value, null);
        }

        @SuppressWarnings("unchecked")
        private void complete(Object value, MessagingException failure) {
            completeAsync(() -> {
                if (failure != null) {
                    future.completeExceptionally(failure);
                } else {
                    future.complete((R) value);
                }
            });
        }
    }

    private final class Listener<T> implements Subscription {
        private final Scope scope;
        private final MessageType<T> type;
        private final SerialQueue queue;
        private final MessageHandler<T> handler;
        private final DropReporter drops;

        private Listener(Scope scope, MessageType<T> type, SerialQueue queue, MessageHandler<T> handler) {
            this.scope = scope;
            this.type = type;
            this.queue = queue;
            this.handler = handler;
            this.drops = new DropReporter(problem(QUEUE_FULL_DIAGNOSTIC, "owner", scope.owner, "type", type.key()),
                    diagnostics, clock, DropReporter.INTERVAL_MILLIS);
        }

        private void offer(MessageContext context, String json) {
            T payload;
            try {
                payload = type.codec().decode(json);
            } catch (Exception | LinkageError failure) {
                reject("codec");
                return;
            }
            if (!queue.offer(() -> deliver(context, payload)) && !queue.closed()) {
                drops.record();
            }
        }

        private void deliver(MessageContext context, T payload) {
            if (queue.closed()) {
                return;
            }
            try {
                handler.handle(context, payload);
            } catch (Exception | LinkageError failure) {
                diagnostics.accept(problem(HANDLER_FAILED, "owner", scope.owner, "type", type.key())
                        .withCorrelationId(UUID.randomUUID().toString()));
            }
        }

        @Override
        public boolean active() {
            return !queue.closed();
        }

        @Override
        public void cancel() {
            if (!queue.closed()) {
                queue.close();
                List<Listener<?>> list = listeners.get(type.key());
                if (list != null) {
                    list.remove(this);
                }
                scope.subscriptions.remove(this);
            }
        }
    }

    private final class Responder<Q, R> implements Subscription {
        private final Scope scope;
        private final MessageType<Q> requestType;
        private final MessageType<R> responseType;
        private final SerialQueue queue;
        private final MessageResponder<Q, R> responder;

        private Responder(Scope scope, MessageType<Q> requestType, MessageType<R> responseType,
                SerialQueue queue, MessageResponder<Q, R> responder) {
            this.scope = scope;
            this.requestType = requestType;
            this.responseType = responseType;
            this.queue = queue;
            this.responder = responder;
        }

        private void offer(Active current, Envelope request) {
            Q payload;
            try {
                payload = requestType.codec().decode(request.payload.toString());
            } catch (Exception | LinkageError failure) {
                replyError(current, request, MessagingException.FORMAT);
                return;
            }
            if (!queue.offer(() -> run(current, request, payload))) {
                replyError(current, request, MessagingException.REJECTED);
            }
        }

        private void run(Active current, Envelope request, Q payload) {
            if (queue.closed()) {
                replyError(current, request, MessagingException.NO_RESPONDER);
                return;
            }
            if (clock.getAsLong() > request.timestamp + request.ttl) {
                return;
            }
            CompletionStage<R> stage;
            try {
                stage = responder.respond(context(request), payload);
            } catch (Exception | LinkageError failure) {
                stage = null;
            }
            if (stage == null) {
                failed(current, request);
                return;
            }
            stage.whenComplete((value, failure) -> {
                if (failure != null || value == null) {
                    failed(current, request);
                    return;
                }
                JsonObject body;
                try {
                    body = encodePayload(current, responseType, value);
                } catch (MessagingException invalid) {
                    failed(current, request);
                    return;
                }
                reply(current, request, Envelope.Kind.RESPONSE, responseType.key(), body);
            });
        }

        private void failed(Active current, Envelope request) {
            diagnostics.accept(problem(HANDLER_FAILED, "owner", scope.owner, "type", requestType.key())
                    .withCorrelationId(UUID.randomUUID().toString()));
            replyError(current, request, MessagingException.REMOTE_FAILED);
        }

        @Override
        public boolean active() {
            return !queue.closed();
        }

        @Override
        public void cancel() {
            if (!queue.closed()) {
                queue.close();
                responders.remove(requestType.key(), this);
                scope.subscriptions.remove(this);
            }
        }
    }

    private final class Scope implements MessagingScope {
        private final String owner;
        private final Set<Subscription> subscriptions =
                Collections.newSetFromMap(new ConcurrentHashMap<Subscription, Boolean>());
        private final Set<UUID> requests = Collections.newSetFromMap(new ConcurrentHashMap<UUID, Boolean>());
        private final AtomicBoolean closed = new AtomicBoolean();

        private Scope(String owner) {
            this.owner = owner;
        }

        @Override
        public String ownerId() {
            return owner;
        }

        @Override
        public <T> CompletionStage<Void> send(MessageTarget target, MessageType<T> type, T payload) {
            return DefaultMessagingService.this.send(this, target, type, payload);
        }

        @Override
        public <Q, R> CompletionStage<R> request(String serverId, MessageType<Q> request, Q payload,
                MessageType<R> response, Duration timeout) {
            return DefaultMessagingService.this.request(this, serverId, request, payload, response, timeout);
        }

        @Override
        public <T> Subscription listen(MessageType<T> type, EventDispatch dispatch, MessageHandler<T> handler) {
            Objects.requireNonNull(type, "type");
            Objects.requireNonNull(handler, "handler");
            requireOpen();
            Listener<T> listener = new Listener<T>(this, type, queue(dispatch), handler);
            subscriptions.add(listener);
            listeners.computeIfAbsent(type.key(), ignored -> new CopyOnWriteArrayList<Listener<?>>()).add(listener);
            if (closed.get()) {
                listener.cancel();
                throw new IllegalStateException("Messaging scope is closed");
            }
            return listener;
        }

        @Override
        public <Q, R> Subscription respond(MessageType<Q> request, MessageType<R> response,
                EventDispatch dispatch, MessageResponder<Q, R> responder) {
            Objects.requireNonNull(request, "request");
            Objects.requireNonNull(response, "response");
            Objects.requireNonNull(responder, "responder");
            requireOpen();
            Responder<Q, R> candidate = new Responder<Q, R>(this, request, response, queue(dispatch), responder);
            if (responders.putIfAbsent(request.key(), candidate) != null) {
                throw new IllegalStateException("A responder of " + request.key() + " is active");
            }
            subscriptions.add(candidate);
            if (closed.get()) {
                candidate.cancel();
                throw new IllegalStateException("Messaging scope is closed");
            }
            return candidate;
        }

        private SerialQueue queue(EventDispatch dispatch) {
            int capacity = active == null ? MessagingSettings.DEFAULT_SUBSCRIPTION_QUEUE
                    : active.settings.subscriptionQueue();
            return new SerialQueue(capacity, executors.executor(dispatch));
        }

        private void requireOpen() {
            if (closed.get()) {
                throw new IllegalStateException("Messaging scope is closed");
            }
        }

        @Override
        public boolean closed() {
            return closed.get();
        }

        @Override
        public void close() {
            if (closed.compareAndSet(false, true)) {
                for (Subscription subscription : new ArrayList<Subscription>(subscriptions)) {
                    subscription.cancel();
                }
                for (UUID id : new ArrayList<UUID>(requests)) {
                    finish(id, null, error(MessagingException.CLOSED));
                }
                scopes.remove(this);
            }
        }
    }
}
