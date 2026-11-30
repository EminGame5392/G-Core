// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.integration.luckperms;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Collections;
import java.util.UUID;
import net.luckperms.api.util.Tristate;
import org.junit.jupiter.api.Test;
import xyz.gortex.gmcplugins.core.permission.PermissionContexts;
import xyz.gortex.gmcplugins.core.permission.PermissionDecision;
import xyz.gortex.gmcplugins.core.permission.PermissionHealth;
import xyz.gortex.gmcplugins.core.permission.PermissionProvider;
import xyz.gortex.gmcplugins.core.permission.PermissionProviderRegistration;
import xyz.gortex.gmcplugins.core.permission.PermissionRequest;
import xyz.gortex.gmcplugins.core.permission.PermissionService;
import xyz.gortex.gmcplugins.core.permission.PermissionSubject;
import xyz.gortex.gmcplugins.core.permission.PermissionSubjectType;
import xyz.gortex.gmcplugins.core.permission.PermissionValue;

class LuckPermsPermissionProviderTest {
    private static final UUID ALICE = UUID.fromString("00112233-4455-6677-8899-aabbccddeeff");

    @Test
    void checksOnlyAlreadyLoadedUserDataWithNormalizedContexts() {
        LuckPermsApiFake fake = new LuckPermsApiFake(ALICE, Tristate.TRUE);
        LuckPermsPermissionProvider provider = new LuckPermsPermissionProvider(fake.api());

        PermissionDecision decision = provider.check(request(ALICE));

        assertEquals(PermissionValue.ALLOW, decision.value());
        assertEquals(0, fake.loadCalls());
        assertEquals("g-alchemist.use", fake.permission());
        assertEquals("spawn", fake.queryOptions().context().getAnyValue("world").get());
    }

    @Test
    void mapsFalseUndefinedAndMissingUserExactly() {
        LuckPermsApiFake denied = new LuckPermsApiFake(ALICE, Tristate.FALSE);
        LuckPermsApiFake undefined = new LuckPermsApiFake(ALICE, Tristate.UNDEFINED);
        LuckPermsApiFake missing = new LuckPermsApiFake(null, Tristate.TRUE);

        assertEquals(
                PermissionValue.DENY,
                new LuckPermsPermissionProvider(denied.api()).check(request(ALICE)).value());
        assertEquals(
                PermissionValue.UNDEFINED,
                new LuckPermsPermissionProvider(undefined.api()).check(request(ALICE)).value());
        assertEquals(
                PermissionValue.UNDEFINED,
                new LuckPermsPermissionProvider(missing.api()).check(request(ALICE)).value());
        assertFalse(new LuckPermsPermissionProvider(denied.api())
                .check(request(null)).isAllowed());
    }

    @Test
    void integrationOwnsRegistrationLifecycleAndDegradedState() {
        RecordingPermissionService service = new RecordingPermissionService(false);
        LuckPermsIntegration integration =
                new LuckPermsIntegration(service, new LuckPermsApiFake(ALICE, Tristate.TRUE).api());

        assertEquals(LuckPermsIntegration.State.UNAVAILABLE, integration.state());
        assertTrue(integration.start());
        assertTrue(integration.start());
        assertEquals(1, service.registrations);
        assertEquals(LuckPermsIntegration.State.AVAILABLE, integration.state());

        integration.close();
        assertTrue(service.closed);
        assertEquals(LuckPermsIntegration.State.STOPPED, integration.state());

        LuckPermsIntegration failed = new LuckPermsIntegration(
                new RecordingPermissionService(true),
                new LuckPermsApiFake(ALICE, Tristate.TRUE).api());
        assertFalse(failed.start());
        assertEquals(LuckPermsIntegration.State.DEGRADED, failed.state());
    }

    private static PermissionRequest request(UUID uniqueId) {
        return PermissionRequest.of(
                PermissionSubject.of(PermissionSubjectType.PLAYER, "Alice", uniqueId),
                "g-alchemist.use",
                PermissionContexts.of(Collections.singletonMap("world", "spawn")));
    }

    private static final class RecordingPermissionService implements PermissionService {
        private final boolean fail;
        private int registrations;
        private boolean closed;

        private RecordingPermissionService(boolean fail) {
            this.fail = fail;
        }

        @Override
        public PermissionDecision check(PermissionRequest request) {
            return PermissionDecision.deny("test");
        }

        @Override
        public boolean isAllowed(PermissionRequest request) {
            return false;
        }

        @Override
        public PermissionProviderRegistration register(PermissionProvider provider) {
            if (fail) {
                throw new IllegalStateException("duplicate");
            }
            registrations++;
            return new PermissionProviderRegistration() {
                @Override
                public PermissionProvider provider() {
                    return provider;
                }

                @Override
                public void close() {
                    closed = true;
                }
            };
        }

        @Override
        public PermissionHealth health() {
            return PermissionHealth.healthy(Collections.<String>emptyList());
        }
    }
}
