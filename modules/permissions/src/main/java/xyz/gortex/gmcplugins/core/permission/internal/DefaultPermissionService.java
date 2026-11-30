// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.permission.internal;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;
import xyz.gortex.gmcplugins.core.permission.PermissionContexts;
import xyz.gortex.gmcplugins.core.permission.PermissionDecision;
import xyz.gortex.gmcplugins.core.permission.PermissionHealth;
import xyz.gortex.gmcplugins.core.permission.PermissionProvider;
import xyz.gortex.gmcplugins.core.permission.PermissionProviderRegistration;
import xyz.gortex.gmcplugins.core.permission.PermissionRequest;
import xyz.gortex.gmcplugins.core.permission.PermissionService;
import xyz.gortex.gmcplugins.core.permission.PermissionValue;
import xyz.gortex.gmcplugins.core.result.GCoreProblem;

/** Fail-closed permission service over immutable provider snapshots. */
public final class DefaultPermissionService implements PermissionService {
    private final ProviderChain chain = new ProviderChain();
    private final DefaultPermissionHealth health;

    public DefaultPermissionService(Consumer<GCoreProblem> diagnostics) {
        this.health = new DefaultPermissionHealth(diagnostics);
    }

    @Override
    public PermissionDecision check(PermissionRequest request) {
        PermissionRequest normalized;
        try {
            normalized = normalize(Objects.requireNonNull(request, "request"));
        } catch (RuntimeException error) {
            return failure("g-core");
        }
        List<ProviderEntry> snapshot = chain.snapshot();
        for (ProviderEntry entry : snapshot) {
            PermissionProvider provider = entry.provider();
            PermissionDecision decision;
            try {
                decision = provider.check(normalized);
                if (decision == null || !entry.id().equals(decision.providerId())) {
                    return failure(entry.id());
                }
            } catch (RuntimeException error) {
                return failure(entry.id());
            }
            if (decision.value() != PermissionValue.UNDEFINED) {
                return decision;
            }
        }
        return PermissionDecision.deny("safe-default");
    }

    @Override
    public boolean isAllowed(PermissionRequest request) {
        return check(request).isAllowed();
    }

    @Override
    public PermissionProviderRegistration register(PermissionProvider provider) {
        return chain.register(provider);
    }

    @Override
    public PermissionHealth health() {
        return health.snapshot(chain.snapshot());
    }

    private PermissionDecision failure(String providerId) {
        GCoreProblem problem = GCoreProblem.of(
                "PERMISSION_PROVIDER_FAILURE", "gcore.error.permission.provider-failure")
                .withCorrelationId(UUID.randomUUID().toString());
        health.degraded(problem);
        return PermissionDecision.failure(providerId, problem);
    }

    private static PermissionRequest normalize(PermissionRequest request) {
        Map<String, String> normalized = new LinkedHashMap<String, String>();
        for (Map.Entry<String, String> entry : request.contexts().asMap().entrySet()) {
            String value = entry.getValue().trim().toLowerCase(Locale.ROOT);
            if (value.isEmpty() || value.length() > 128) {
                throw new IllegalArgumentException("Permission context value is invalid");
            }
            normalized.put(entry.getKey(), value);
        }
        return PermissionRequest.of(
                request.subject(), request.node(), PermissionContexts.of(normalized));
    }
}
