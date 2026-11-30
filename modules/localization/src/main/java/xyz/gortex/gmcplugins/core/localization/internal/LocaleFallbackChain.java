// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.localization.internal;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import xyz.gortex.gmcplugins.core.localization.LocaleContext;

/** Produces the stable locale fallback order for one render. */
public final class LocaleFallbackChain {
    public List<String> resolve(LocaleContext context) {
        LocaleContext checked = Objects.requireNonNull(context, "context");
        Set<String> locales = new LinkedHashSet<String>();
        if (!checked.forceServerLocale()) {
            add(locales, checked.explicitLocale().orElse(null));
            add(locales, checked.clientLocale().orElse(null));
        }
        add(locales, checked.serverLocale());
        locales.add("ru_RU");
        return java.util.Collections.unmodifiableList(new ArrayList<String>(locales));
    }

    private static void add(Set<String> locales, Locale locale) {
        if (locale == null || locale.getLanguage().isEmpty()) {
            return;
        }
        String country = locale.getCountry();
        if (country.isEmpty()) {
            return;
        }
        locales.add(locale.getLanguage().toLowerCase(Locale.ROOT)
                + '_'
                + country.toUpperCase(Locale.ROOT));
    }
}
