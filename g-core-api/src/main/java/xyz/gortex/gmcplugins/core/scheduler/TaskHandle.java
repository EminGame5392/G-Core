// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.scheduler;

import java.util.Optional;
import java.util.UUID;
import xyz.gortex.gmcplugins.core.result.GCoreProblem;

/** Cancellation and observation handle for one task. */
public interface TaskHandle {
    UUID id();
    TaskTarget target();
    TaskStatus status();
    Optional<GCoreProblem> problem();
    boolean cancel();
}
