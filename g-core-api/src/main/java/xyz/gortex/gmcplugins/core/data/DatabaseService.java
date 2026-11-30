// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.data;

import java.util.concurrent.CompletionStage;

/** Opens isolated, migrated storages for plugin owners. */
public interface DatabaseService {
    /**
     * Resolves the owner's profile and applies pending migrations off the calling thread.
     * The stage fails with {@link DatabaseException} when the storage cannot be used.
     * An owner has at most one open registration per service.
     *
     * @param definition storage definition
     * @return registration available after all migrations are applied
     */
    CompletionStage<DatabaseRegistration> open(DatabaseDefinition definition);
}
