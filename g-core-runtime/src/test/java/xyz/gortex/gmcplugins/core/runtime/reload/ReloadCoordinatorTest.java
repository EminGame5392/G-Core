// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.runtime.reload;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import org.junit.jupiter.api.Test;
import xyz.gortex.gmcplugins.core.config.ReloadResult;
import xyz.gortex.gmcplugins.core.result.GCoreProblem;
import xyz.gortex.gmcplugins.core.result.GCoreResult;

class ReloadCoordinatorTest {
    private static final RevisionKey<String> CONFIG =
            RevisionKey.of("configuration", String.class);
    private static final RevisionKey<String> LOCALE =
            RevisionKey.of("localization", String.class);

    @Test
    void failedParticipantKeepsWholePreviousRevision() {
        ReloadCoordinator coordinator = coordinatorWithRevision(7L, "old-config", "old-locale");
        coordinator.register("config", successful(CONFIG, "new-config"));
        coordinator.register("locale", failed("LOCALIZATION_PACK_INVALID"));

        ReloadResult result = coordinator.reload().toCompletableFuture().join();

        assertFalse(result.applied());
        assertEquals("LOCALIZATION_PACK_INVALID", result.problem().get().code());
        assertEquals(7L, coordinator.current().number());
        assertEquals("old-config", coordinator.current().value(CONFIG));
        assertEquals("old-locale", coordinator.current().value(LOCALE));
    }

    @Test
    void secondConcurrentReloadIsRejected() {
        CompletableFuture<GCoreResult<ReloadCandidate>> pending = new CompletableFuture<>();
        ReloadCoordinator coordinator = new ReloadCoordinator(RuntimeRevision.empty());
        coordinator.register("pending", current -> pending);

        CompletionStage<ReloadResult> first = coordinator.reload();
        ReloadResult second = coordinator.reload().toCompletableFuture().join();

        assertEquals("RELOAD_ALREADY_RUNNING", second.problem().get().code());
        assertFalse(first.toCompletableFuture().isDone());

        pending.complete(GCoreResult.success(ReloadCandidate.of(CONFIG, "ready")));
        assertTrue(first.toCompletableFuture().join().applied());
    }

    @Test
    void successfulCandidatesPublishOneNewRevision() {
        ReloadCoordinator coordinator = coordinatorWithRevision(2L, "old", "ru_RU");
        coordinator.register("config", successful(CONFIG, "new"));
        coordinator.register("locale", successful(LOCALE, "en_US"));

        ReloadResult result = coordinator.reload().toCompletableFuture().join();

        assertTrue(result.applied());
        assertEquals(2L, result.previousRevision());
        assertEquals(3L, result.activeRevision());
        assertEquals("new", coordinator.current().value(CONFIG));
        assertEquals("en_US", coordinator.current().value(LOCALE));
    }

    @Test
    void closedRegistrationIsNotPreparedAndIdsCanBeReused() {
        List<String> calls = new ArrayList<String>();
        ReloadCoordinator coordinator = new ReloadCoordinator(RuntimeRevision.empty());
        ReloadParticipantRegistration registration = coordinator.register(
                "config", current -> {
                    calls.add("closed");
                    return CompletableFuture.completedFuture(
                            GCoreResult.success(ReloadCandidate.of(CONFIG, "old")));
                });
        assertEquals("config", registration.id());
        registration.close();
        registration.close();
        coordinator.register("config", current -> {
            calls.add("active");
            return CompletableFuture.completedFuture(
                    GCoreResult.success(ReloadCandidate.of(CONFIG, "new")));
        });

        coordinator.reload().toCompletableFuture().join();

        assertEquals(Collections.singletonList("active"), calls);
        assertEquals("new", coordinator.current().value(CONFIG));
    }

    @Test
    void participantExceptionsBecomeSafeProblems() {
        ReloadCoordinator coordinator = new ReloadCoordinator(RuntimeRevision.empty());
        coordinator.register("broken", current -> {
            throw new IllegalStateException("sensitive implementation detail");
        });

        ReloadResult result = coordinator.reload().toCompletableFuture().join();

        assertFalse(result.applied());
        assertEquals("RELOAD_PARTICIPANT_FAILED", result.problem().get().code());
        assertEquals("broken", result.problem().get().context().get("participant"));
        assertFalse(result.problem().get().context().containsValue("sensitive implementation detail"));
    }

    @Test
    void exceptionalParticipantStagesBecomeSafeProblems() {
        ReloadCoordinator coordinator = new ReloadCoordinator(RuntimeRevision.empty());
        CompletableFuture<GCoreResult<ReloadCandidate>> failedStage = new CompletableFuture<>();
        failedStage.completeExceptionally(new IllegalStateException("not for diagnostics"));
        coordinator.register("async-broken", current -> failedStage);

        ReloadResult result = coordinator.reload().toCompletableFuture().join();

        assertEquals("RELOAD_PARTICIPANT_FAILED", result.problem().get().code());
        assertEquals("async-broken", result.problem().get().context().get("participant"));
    }

    @Test
    void participantsArePreparedInStableIdOrder() {
        List<String> calls = new ArrayList<String>();
        ReloadCoordinator coordinator = new ReloadCoordinator(RuntimeRevision.empty());
        coordinator.register("z-last", recording(calls, "z-last", LOCALE, "ru_RU"));
        coordinator.register("a-first", recording(calls, "a-first", CONFIG, "ready"));

        coordinator.reload().toCompletableFuture().join();

        assertEquals(Arrays.asList("a-first", "z-last"), calls);
    }

    @Test
    void completionClearsReloadGuardBeforeNextAttempt() {
        ReloadCoordinator coordinator = new ReloadCoordinator(RuntimeRevision.empty());
        coordinator.register("config", successful(CONFIG, "ready"));

        assertTrue(coordinator.reload().toCompletableFuture().join().applied());
        assertTrue(coordinator.reload().toCompletableFuture().join().applied());
        assertEquals(2L, coordinator.current().number());
    }

    @Test
    void duplicateCandidateKeysRejectWholeReload() {
        ReloadCoordinator coordinator = coordinatorWithRevision(4L, "old", "ru_RU");
        coordinator.register("first", successful(CONFIG, "one"));
        coordinator.register("second", successful(CONFIG, "two"));

        ReloadResult result = coordinator.reload().toCompletableFuture().join();

        assertFalse(result.applied());
        assertEquals("RELOAD_DUPLICATE_KEY", result.problem().get().code());
        assertEquals(4L, coordinator.current().number());
        assertEquals("old", coordinator.current().value(CONFIG));
    }

    @Test
    void revisionCopiesValuesAndChecksKeyTypes() {
        Map<RevisionKey<?>, Object> values = new LinkedHashMap<RevisionKey<?>, Object>();
        values.put(CONFIG, "ready");
        RuntimeRevision revision = RuntimeRevision.of(3L, values);
        values.clear();

        assertEquals(3L, revision.number());
        assertEquals("ready", revision.value(CONFIG));
        assertTrue(revision.find(CONFIG).isPresent());
        assertFalse(revision.find(RevisionKey.of("missing", String.class)).isPresent());
        assertThrows(
                java.util.NoSuchElementException.class,
                () -> revision.value(RevisionKey.of("missing", String.class)));
        assertThrows(UnsupportedOperationException.class, () -> revision.values().clear());
        assertThrows(IllegalArgumentException.class, () -> RuntimeRevision.of(-1L, values));
        assertThrows(
                IllegalArgumentException.class,
                () -> RuntimeRevision.of(0L, Collections.<RevisionKey<?>, Object>singletonMap(
                        CONFIG, Integer.valueOf(4))));
    }

    @Test
    void revisionKeysHaveTypedValueSemantics() {
        RevisionKey<String> same = RevisionKey.of("configuration", String.class);

        assertEquals(CONFIG, CONFIG);
        assertEquals(CONFIG, same);
        assertEquals(CONFIG.hashCode(), same.hashCode());
        assertNotEquals(CONFIG, RevisionKey.of("configuration", Object.class));
        assertNotEquals(CONFIG, "configuration");
        assertEquals("configuration<java.lang.String>", CONFIG.toString());
        assertThrows(IllegalArgumentException.class, () -> RevisionKey.of("Bad Id", String.class));
    }

    @Test
    void malformedCandidateRejectsWholeReload() {
        ReloadCoordinator coordinator = coordinatorWithRevision(3L, "old", "ru_RU");
        coordinator.register("malformed", current -> CompletableFuture.completedFuture(
                GCoreResult.success(new ReloadCandidate() {
                    @Override
                    public RevisionKey<?> key() {
                        return CONFIG;
                    }

                    @Override
                    public Object value() {
                        return Integer.valueOf(12);
                    }
                })));

        ReloadResult result = coordinator.reload().toCompletableFuture().join();

        assertEquals("RELOAD_CANDIDATE_INVALID", result.problem().get().code());
        assertEquals(3L, coordinator.current().number());
    }

    @Test
    void coordinatorRejectsDuplicateParticipantIds() {
        ReloadCoordinator coordinator = new ReloadCoordinator(RuntimeRevision.empty());
        coordinator.register("config", successful(CONFIG, "one"));

        assertThrows(
                IllegalArgumentException.class,
                () -> coordinator.register("config", successful(CONFIG, "two")));
        assertThrows(
                IllegalArgumentException.class,
                () -> coordinator.register("Bad Id", successful(CONFIG, "two")));
    }

    private static ReloadCoordinator coordinatorWithRevision(
            long number, String config, String locale) {
        Map<RevisionKey<?>, Object> values = new LinkedHashMap<RevisionKey<?>, Object>();
        values.put(CONFIG, config);
        values.put(LOCALE, locale);
        return new ReloadCoordinator(RuntimeRevision.of(number, values));
    }

    private static ReloadParticipant successful(RevisionKey<String> key, String value) {
        return current -> CompletableFuture.completedFuture(
                GCoreResult.success(ReloadCandidate.of(key, value)));
    }

    private static ReloadParticipant failed(String code) {
        return current -> CompletableFuture.completedFuture(GCoreResult.failure(
                GCoreProblem.of(code, "gcore.error.reload")));
    }

    private static ReloadParticipant recording(
            List<String> calls, String id, RevisionKey<String> key, String value) {
        return current -> {
            calls.add(id);
            return CompletableFuture.completedFuture(
                    GCoreResult.success(ReloadCandidate.of(key, value)));
        };
    }
}
