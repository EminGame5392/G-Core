// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.localization.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Arrays;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import xyz.gortex.gmcplugins.core.localization.LocaleContext;

class LocaleFallbackChainTest {
    @Test
    void removesDuplicatesAndAlwaysEndsWithRussian() {
        LocaleContext context = LocaleContext.of(
                new Locale("en", "US"),
                new Locale("en", "US"),
                new Locale("de", "DE"),
                false);

        assertEquals(
                Arrays.asList("en_US", "de_DE", "ru_RU"),
                new LocaleFallbackChain().resolve(context));
    }

    @Test
    void forcedModeStartsWithServerLocale() {
        LocaleContext context = LocaleContext.of(
                new Locale("en", "US"),
                new Locale("uk", "UA"),
                new Locale("de", "DE"),
                true);

        assertEquals(
                Arrays.asList("de_DE", "ru_RU"),
                new LocaleFallbackChain().resolve(context));
    }
}
