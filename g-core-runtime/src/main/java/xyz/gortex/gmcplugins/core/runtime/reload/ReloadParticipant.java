// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.runtime.reload;

import java.util.concurrent.CompletionStage;
import xyz.gortex.gmcplugins.core.result.GCoreResult;

/** Prepares state without publishing it or performing post-commit callbacks. */
public interface ReloadParticipant {
    CompletionStage<GCoreResult<ReloadCandidate>> prepare(RuntimeRevision current);
}
