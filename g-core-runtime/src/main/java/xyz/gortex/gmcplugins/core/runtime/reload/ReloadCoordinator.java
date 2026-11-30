// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.runtime.reload;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Pattern;
import xyz.gortex.gmcplugins.core.config.ReloadResult;
import xyz.gortex.gmcplugins.core.result.GCoreProblem;
import xyz.gortex.gmcplugins.core.result.GCoreResult;

/** Coordinates prepare and one atomic publication across reload participants. */
public final class ReloadCoordinator {
    private static final Pattern PARTICIPANT_ID =
            Pattern.compile("[a-z0-9][a-z0-9._-]{0,63}");

    private final AtomicReference<RuntimeRevision> revisions;
    private final AtomicBoolean reloading = new AtomicBoolean();
    private final Object participantsLock = new Object();
    private final Map<String, ReloadParticipant> participants =
            new LinkedHashMap<String, ReloadParticipant>();

    public ReloadCoordinator(RuntimeRevision initialRevision) {
        this.revisions = new AtomicReference<RuntimeRevision>(
                Objects.requireNonNull(initialRevision, "initialRevision"));
    }

    public RuntimeRevision current() {
        return revisions.get();
    }

    public ReloadParticipantRegistration register(String id, ReloadParticipant participant) {
        String checkedId = requireParticipantId(id);
        ReloadParticipant checkedParticipant = Objects.requireNonNull(participant, "participant");
        synchronized (participantsLock) {
            if (participants.containsKey(checkedId)) {
                throw new IllegalArgumentException(
                        "Reload participant is already registered: " + checkedId);
            }
            participants.put(checkedId, checkedParticipant);
        }
        return new ReloadParticipantRegistration(
                checkedId, () -> remove(checkedId, checkedParticipant));
    }

    public CompletionStage<ReloadResult> reload() {
        RuntimeRevision captured = current();
        if (!reloading.compareAndSet(false, true)) {
            return CompletableFuture.completedFuture(ReloadResult.rejected(
                    captured.number(),
                    problem("RELOAD_ALREADY_RUNNING", "gcore.error.reload.already-running")));
        }

        List<ParticipantEntry> snapshot = participantSnapshot();
        List<CompletableFuture<GCoreResult<ReloadCandidate>>> prepared =
                new ArrayList<CompletableFuture<GCoreResult<ReloadCandidate>>>(snapshot.size());
        for (ParticipantEntry entry : snapshot) {
            prepared.add(prepare(entry, captured));
        }

        CompletableFuture<?>[] futures = prepared.toArray(new CompletableFuture<?>[prepared.size()]);
        CompletionStage<ReloadResult> result = CompletableFuture.allOf(futures)
                .thenApply(ignored -> publish(captured, prepared));
        return result.whenComplete((ignored, error) -> reloading.set(false));
    }

    private CompletableFuture<GCoreResult<ReloadCandidate>> prepare(
            ParticipantEntry entry, RuntimeRevision current) {
        CompletionStage<GCoreResult<ReloadCandidate>> stage;
        try {
            stage = Objects.requireNonNull(
                    entry.participant.prepare(current), "participant stage");
        } catch (RuntimeException error) {
            return CompletableFuture.completedFuture(participantFailure(entry.id));
        }
        return stage.handle((result, error) -> {
            if (error != null || result == null) {
                return participantFailure(entry.id);
            }
            return result;
        }).toCompletableFuture();
    }

    private ReloadResult publish(
            RuntimeRevision captured,
            List<CompletableFuture<GCoreResult<ReloadCandidate>>> prepared) {
        List<GCoreResult<ReloadCandidate>> results =
                new ArrayList<GCoreResult<ReloadCandidate>>(prepared.size());
        for (CompletableFuture<GCoreResult<ReloadCandidate>> future : prepared) {
            results.add(future.join());
        }

        GCoreResult<RuntimeRevision> merged = merge(captured, results);
        if (!merged.isSuccess()) {
            return ReloadResult.rejected(captured.number(), merged.problem().get());
        }

        RuntimeRevision candidate = merged.value().get();
        if (!revisions.compareAndSet(captured, candidate)) {
            RuntimeRevision active = current();
            return ReloadResult.rejected(
                    active.number(),
                    problem("RELOAD_REVISION_CONFLICT", "gcore.error.reload.revision-conflict"));
        }
        return ReloadResult.applied(captured.number(), candidate.number());
    }

    private GCoreResult<RuntimeRevision> merge(
            RuntimeRevision current,
            List<GCoreResult<ReloadCandidate>> candidates) {
        Map<RevisionKey<?>, Object> values =
                new LinkedHashMap<RevisionKey<?>, Object>(current.values());
        Set<RevisionKey<?>> preparedKeys = new HashSet<RevisionKey<?>>();
        for (GCoreResult<ReloadCandidate> result : candidates) {
            if (!result.isSuccess()) {
                return GCoreResult.failure(result.problem().get());
            }
            ReloadCandidate candidate = result.value().get();
            if (candidate == null || candidate.key() == null || candidate.value() == null) {
                return GCoreResult.failure(problem(
                        "RELOAD_CANDIDATE_INVALID", "gcore.error.reload.candidate-invalid"));
            }
            if (!preparedKeys.add(candidate.key())) {
                return GCoreResult.failure(problem(
                        "RELOAD_DUPLICATE_KEY", "gcore.error.reload.duplicate-key"));
            }
            if (!candidate.key().type().isInstance(candidate.value())) {
                return GCoreResult.failure(problem(
                        "RELOAD_CANDIDATE_INVALID", "gcore.error.reload.candidate-invalid"));
            }
            values.put(candidate.key(), candidate.value());
        }
        return GCoreResult.success(RuntimeRevision.of(current.number() + 1L, values));
    }

    private List<ParticipantEntry> participantSnapshot() {
        Map<String, ReloadParticipant> ordered;
        synchronized (participantsLock) {
            ordered = new TreeMap<String, ReloadParticipant>(participants);
        }
        List<ParticipantEntry> snapshot = new ArrayList<ParticipantEntry>(ordered.size());
        for (Map.Entry<String, ReloadParticipant> entry : ordered.entrySet()) {
            snapshot.add(new ParticipantEntry(entry.getKey(), entry.getValue()));
        }
        return Collections.unmodifiableList(snapshot);
    }

    private void remove(String id, ReloadParticipant participant) {
        synchronized (participantsLock) {
            if (participants.get(id) == participant) {
                participants.remove(id);
            }
        }
    }

    private static GCoreResult<ReloadCandidate> participantFailure(String participantId) {
        return GCoreResult.failure(problem(
                "RELOAD_PARTICIPANT_FAILED", "gcore.error.reload.participant-failed")
                .withContext(Collections.singletonMap("participant", participantId)));
    }

    private static GCoreProblem problem(String code, String messageKey) {
        return GCoreProblem.of(code, messageKey);
    }

    private static String requireParticipantId(String value) {
        Objects.requireNonNull(value, "id");
        if (!PARTICIPANT_ID.matcher(value).matches()) {
            throw new IllegalArgumentException(
                    "id must match " + PARTICIPANT_ID.pattern());
        }
        return value;
    }

    private static final class ParticipantEntry {
        private final String id;
        private final ReloadParticipant participant;

        private ParticipantEntry(String id, ReloadParticipant participant) {
            this.id = id;
            this.participant = participant;
        }
    }
}
