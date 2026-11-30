// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.integration.luckperms;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import net.luckperms.api.LuckPerms;
import net.luckperms.api.context.ImmutableContextSet;
import net.luckperms.api.model.user.User;
import net.luckperms.api.query.QueryOptions;
import net.luckperms.api.query.QueryMode;
import net.luckperms.api.util.Tristate;
import xyz.gortex.gmcplugins.core.permission.PermissionDecision;
import xyz.gortex.gmcplugins.core.permission.PermissionProvider;
import xyz.gortex.gmcplugins.core.permission.PermissionProviderTier;
import xyz.gortex.gmcplugins.core.permission.PermissionRequest;

/** LuckPerms adapter restricted to already loaded cached user data. */
public final class LuckPermsPermissionProvider implements PermissionProvider {
    private final LuckPerms luckPerms;

    public LuckPermsPermissionProvider(LuckPerms luckPerms) {
        this.luckPerms = Objects.requireNonNull(luckPerms, "luckPerms");
    }

    @Override
    public String id() {
        return "luckperms";
    }

    @Override
    public PermissionProviderTier tier() {
        return PermissionProviderTier.LUCKPERMS;
    }

    @Override
    public PermissionDecision check(PermissionRequest request) {
        Objects.requireNonNull(request, "request");
        UUID uniqueId = request.subject().uniqueId().orElse(null);
        if (uniqueId == null) {
            return PermissionDecision.undefined(id());
        }
        User user = luckPerms.getUserManager().getUser(uniqueId);
        if (user == null) {
            return PermissionDecision.undefined(id());
        }
        ImmutableContextSet.Builder contexts = luckPerms.getContextManager()
                .getContextSetFactory()
                .immutableBuilder();
        for (Map.Entry<String, String> entry : request.contexts().asMap().entrySet()) {
            contexts.add(entry.getKey(), entry.getValue());
        }
        QueryOptions queryOptions = luckPerms.getContextManager()
                .queryOptionsBuilder(QueryMode.CONTEXTUAL)
                .context(contexts.build())
                .build();
        Tristate result = user.getCachedData()
                .getPermissionData(queryOptions)
                .checkPermission(request.node());
        if (result == Tristate.TRUE) {
            return PermissionDecision.allow(id());
        }
        if (result == Tristate.FALSE) {
            return PermissionDecision.deny(id());
        }
        return PermissionDecision.undefined(id());
    }
}
