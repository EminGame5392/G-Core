// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.localization.internal;

import java.util.Map;

/** Supplies an immutable reload input snapshot of locale pack bytes. */
public interface LocalePackRepository {
    Map<LocalePackId, byte[]> load();
}
