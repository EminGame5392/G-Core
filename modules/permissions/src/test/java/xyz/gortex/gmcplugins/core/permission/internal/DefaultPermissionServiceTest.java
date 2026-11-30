// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.permission.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Collections;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import xyz.gortex.gmcplugins.core.permission.PermissionContexts;
import xyz.gortex.gmcplugins.core.permission.PermissionDecision;
import xyz.gortex.gmcplugins.core.permission.PermissionProvider;
import xyz.gortex.gmcplugins.core.permission.PermissionProviderRegistration;
import xyz.gortex.gmcplugins.core.permission.PermissionProviderTier;
import xyz.gortex.gmcplugins.core.permission.PermissionRequest;
import xyz.gortex.gmcplugins.core.permission.PermissionSubject;
import xyz.gortex.gmcplugins.core.permission.PermissionSubjectType;
import xyz.gortex.gmcplugins.core.permission.PermissionValue;

class DefaultPermissionServiceTest {
    @Test
    void providerExceptionFailsClosedWithoutConsultingFallback() {
        AtomicBoolean fallbackCalled = new AtomicBoolean();
        DefaultPermissionService service = new DefaultPermissionService(problem -> { });
        service.register(provider("luckperms", PermissionProviderTier.LUCKPERMS, request -> {
            throw new IllegalStateException("broken");
        }));
        service.register(provider("platform", PermissionProviderTier.PLATFORM, request -> {
            fallbackCalled.set(true);
            return PermissionDecision.allow("platform");
        }));

        PermissionDecision decision = service.check(request(PermissionSubjectType.PLAYER));

        assertEquals(PermissionValue.DENY, decision.value());
        assertEquals("PERMISSION_PROVIDER_FAILURE", decision.problem().get().code());
        assertTrue(decision.problem().get().correlationId().isPresent());
        assertFalse(fallbackCalled.get());
        assertFalse(service.health().healthy());
    }

    @Test
    void onlyUndefinedFallsThroughInTierOrder() {
        StringBuilder order = new StringBuilder();
        DefaultPermissionService service = new DefaultPermissionService(problem -> { });
        service.register(provider("platform", PermissionProviderTier.PLATFORM, request -> {
            order.append('P');
            return PermissionDecision.allow("platform");
        }));
        service.register(provider("luckperms", PermissionProviderTier.LUCKPERMS, request -> {
            order.append('L');
            assertEquals("spawn", request.contexts().get("world").get());
            return PermissionDecision.undefined("luckperms");
        }));

        assertTrue(service.isAllowed(request(PermissionSubjectType.PLAYER)));
        assertEquals("LP", order.toString());
    }

    @Test
    void allUndefinedAndConsoleDenyWithoutBypass() {
        DefaultPermissionService service = new DefaultPermissionService(problem -> { });
        service.register(provider("platform", PermissionProviderTier.PLATFORM,
                request -> PermissionDecision.undefined("platform")));

        PermissionDecision decision = service.check(request(PermissionSubjectType.CONSOLE));

        assertEquals(PermissionValue.DENY, decision.value());
        assertEquals("safe-default", decision.providerId());
        assertFalse(decision.problem().isPresent());
    }

    @Test
    void closingRegistrationRemovesProvider() {
        DefaultPermissionService service = new DefaultPermissionService(problem -> { });
        PermissionProviderRegistration registration = service.register(provider(
                "platform", PermissionProviderTier.PLATFORM,
                request -> PermissionDecision.allow("platform")));
        assertTrue(service.isAllowed(request(PermissionSubjectType.PLAYER)));

        registration.close();
        registration.close();

        assertFalse(service.isAllowed(request(PermissionSubjectType.PLAYER)));
        assertTrue(service.health().activeProviders().isEmpty());
    }

    @Test
    void sameTierKeepsRegistrationOrder() {
        StringBuilder order = new StringBuilder();
        DefaultPermissionService service = new DefaultPermissionService(problem -> { });
        service.register(provider("first", PermissionProviderTier.AUTHORITATIVE, request -> {
            order.append('1');
            return PermissionDecision.undefined("first");
        }));
        service.register(provider("second", PermissionProviderTier.AUTHORITATIVE, request -> {
            order.append('2');
            return PermissionDecision.deny("second");
        }));

        assertFalse(service.isAllowed(request(PermissionSubjectType.PLAYER)));
        assertEquals("12", order.toString());
    }

    @Test
    void oversizedContextFailsClosedBeforeProviderInvocation() {
        AtomicBoolean providerCalled = new AtomicBoolean();
        DefaultPermissionService service = new DefaultPermissionService(problem -> { });
        service.register(provider("platform", PermissionProviderTier.PLATFORM, request -> {
            providerCalled.set(true);
            return PermissionDecision.allow("platform");
        }));
        PermissionRequest request = PermissionRequest.of(
                PermissionSubject.of(PermissionSubjectType.PLAYER, "Alice", null),
                "g-alchemist.use",
                PermissionContexts.of(Collections.singletonMap("world", repeat('a', 129))));

        PermissionDecision decision = service.check(request);

        assertEquals(PermissionValue.DENY, decision.value());
        assertEquals("g-core", decision.providerId());
        assertEquals("PERMISSION_PROVIDER_FAILURE", decision.problem().get().code());
        assertFalse(providerCalled.get());
        assertFalse(service.health().healthy());
    }

    private static PermissionRequest request(PermissionSubjectType type) {
        return PermissionRequest.of(
                PermissionSubject.of(type, "Alice", null),
                "g-alchemist.use",
                PermissionContexts.of(Collections.singletonMap("world", " Spawn ")));
    }

    private static PermissionProvider provider(
            String id,
            PermissionProviderTier tier,
            java.util.function.Function<PermissionRequest, PermissionDecision> check) {
        return new PermissionProvider() {
            @Override
            public String id() {
                return id;
            }

            @Override
            public PermissionProviderTier tier() {
                return tier;
            }

            @Override
            public PermissionDecision check(PermissionRequest request) {
                return check.apply(request);
            }
        };
    }

    private static String repeat(char value, int count) {
        char[] result = new char[count];
        java.util.Arrays.fill(result, value);
        return new String(result);
    }
}
