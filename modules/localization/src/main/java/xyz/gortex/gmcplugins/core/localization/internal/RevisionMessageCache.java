// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.localization.internal;

import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;

/** Rate-limits missing message diagnostics within one active revision. */
public final class RevisionMessageCache {
    private final Consumer<String> diagnostics;
    private final Set<String> missingKeys = new HashSet<String>();
    private long revision = Long.MIN_VALUE;

    public RevisionMessageCache(Consumer<String> diagnostics) {
        this.diagnostics = Objects.requireNonNull(diagnostics, "diagnostics");
    }

    public synchronized void missing(long activeRevision, String key) {
        if (revision != activeRevision) {
            revision = activeRevision;
            missingKeys.clear();
        }
        if (missingKeys.add(Objects.requireNonNull(key, "key"))) {
            diagnostics.accept(key);
        }
    }
}
