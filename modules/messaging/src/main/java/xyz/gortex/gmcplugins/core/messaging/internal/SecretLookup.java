// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.messaging.internal;

import xyz.gortex.gmcplugins.core.config.SecretValue;
import xyz.gortex.gmcplugins.core.result.GCoreResult;

/** Resolves {@code ${SECRET:key}} and {@code ${ENV:NAME}} references. */
@FunctionalInterface
public interface SecretLookup {
    GCoreResult<SecretValue> resolve(String reference);
}
