// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.text;

import xyz.gortex.gmcplugins.core.service.ServiceKey;

/** Stable keys for Adventure extension services. */
public final class TextServiceKeys {
    public static final ServiceKey<TextLocalizationService> LOCALIZATION =
            ServiceKey.of("g-core", "text-localization", TextLocalizationService.class);

    private TextServiceKeys() {
        throw new AssertionError("No instances");
    }
}
