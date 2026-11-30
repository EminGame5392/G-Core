// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.permission;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import xyz.gortex.gmcplugins.core.result.GCoreProblem;

class PermissionContractsTest {
    @Test
    void requestCopiesContextsAndKeepsSubjectIdentity() {
        UUID id = UUID.randomUUID();
        PermissionSubject subject =
                PermissionSubject.of(PermissionSubjectType.PLAYER, "gortex", id);
        Map<String, String> source = new LinkedHashMap<String, String>();
        source.put("world", "overworld");
        PermissionContexts contexts = PermissionContexts.of(source);
        PermissionRequest request = PermissionRequest.of(subject, "g.rtp.use", contexts);
        source.clear();

        assertEquals(PermissionSubjectType.PLAYER, subject.type());
        assertEquals("gortex", subject.name());
        assertEquals(id, subject.uniqueId().get());
        assertSame(subject, request.subject());
        assertEquals("g.rtp.use", request.node());
        assertSame(contexts, request.contexts());
        assertEquals("overworld", contexts.get("world").get());
        assertFalse(PermissionContexts.empty().get("world").isPresent());
        assertThrows(UnsupportedOperationException.class, () -> contexts.asMap().clear());
    }

    @Test
    void requestRejectsMalformedPermissionsAndContexts() {
        PermissionSubject subject =
                PermissionSubject.of(PermissionSubjectType.CONSOLE, "Console", null);
        assertFalse(subject.uniqueId().isPresent());
        assertThrows(
                IllegalArgumentException.class,
                () -> PermissionRequest.of(subject, "single", PermissionContexts.empty()));
        assertThrows(
                IllegalArgumentException.class,
                () -> PermissionRequest.of(subject, "g.rtp Use", PermissionContexts.empty()));
        assertThrows(
                IllegalArgumentException.class,
                () -> PermissionContexts.of(
                        java.util.Collections.singletonMap("Bad Key", "value")));
        assertThrows(
                IllegalArgumentException.class,
                () -> PermissionContexts.of(
                        java.util.Collections.singletonMap("world", " ")));
        assertThrows(
                IllegalArgumentException.class,
                () -> PermissionSubject.of(PermissionSubjectType.SYSTEM, " ", null));
    }

    @Test
    void decisionsAreFailClosedAndIdentifyProvider() {
        PermissionDecision allowed = PermissionDecision.allow("luckperms");
        PermissionDecision denied = PermissionDecision.deny("platform");
        PermissionDecision undefined = PermissionDecision.undefined("vault");
        GCoreProblem problem = GCoreProblem.of("PROVIDER_FAILED", "gcore.error.permission");
        PermissionDecision failed = PermissionDecision.failure("luckperms", problem);

        assertEquals(PermissionValue.ALLOW, allowed.value());
        assertEquals("luckperms", allowed.providerId());
        assertTrue(allowed.isAllowed());
        assertEquals(PermissionValue.DENY, denied.value());
        assertFalse(denied.isAllowed());
        assertEquals(PermissionValue.UNDEFINED, undefined.value());
        assertFalse(undefined.problem().isPresent());
        assertEquals(PermissionValue.DENY, failed.value());
        assertFalse(failed.isAllowed());
        assertSame(problem, failed.problem().get());
        assertThrows(IllegalArgumentException.class, () -> PermissionDecision.allow("Bad Provider"));
    }

    @Test
    void healthCopiesProviderListAndExposesDegradation() {
        List<String> source = new ArrayList<String>(Arrays.asList("luckperms", "platform"));
        PermissionHealth healthy = PermissionHealth.healthy(source);
        source.clear();
        GCoreProblem problem = GCoreProblem.of("CHAIN_DEGRADED", "gcore.error.permission-chain");
        PermissionHealth degraded = PermissionHealth.degraded(
                Arrays.asList("platform"), problem);

        assertTrue(healthy.healthy());
        assertEquals(Arrays.asList("luckperms", "platform"), healthy.activeProviders());
        assertFalse(healthy.problem().isPresent());
        assertFalse(degraded.healthy());
        assertSame(problem, degraded.problem().get());
        assertThrows(UnsupportedOperationException.class, () -> healthy.activeProviders().clear());
    }
}
