// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.paper.internal.text;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import xyz.gortex.gmcplugins.core.localization.LocaleContext;

/** Client locale parsing and the locale context used by the adapter. */
public final class Locales {
    /** Server locale of this slice; a configurable value is outside the legacy slice. */
    public static final Locale SERVER = new Locale("ru", "RU");
    private static final Pattern CLIENT = Pattern.compile("([a-zA-Z]{2,3})(?:[_-]([a-zA-Z]{2}))?");

    private Locales() {
        throw new AssertionError("No instances");
    }

    /**
     * Parses a Minecraft client locale such as {@code ru_ru}.
     *
     * @return locale, or {@code null} for blank or malformed input
     */
    public static Locale parseClient(String value) {
        if (value == null) return null;
        Matcher matcher = CLIENT.matcher(value.trim());
        if (!matcher.matches()) return null;
        String language = matcher.group(1).toLowerCase(Locale.ROOT);
        String country = matcher.group(2) == null ? "" : matcher.group(2).toUpperCase(Locale.ROOT);
        return new Locale(language, country);
    }

    public static LocaleContext forClient(String clientLocale) {
        return LocaleContext.of(null, parseClient(clientLocale), SERVER, false);
    }

    public static LocaleContext server() {
        return LocaleContext.of(null, null, SERVER, false);
    }
}
