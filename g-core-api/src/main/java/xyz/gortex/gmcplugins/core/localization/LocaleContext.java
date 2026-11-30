// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.localization;

import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

/** Locale candidates captured for one rendering operation. */
public final class LocaleContext {
    private final Locale explicitLocale;
    private final Locale clientLocale;
    private final Locale serverLocale;
    private final boolean forceServerLocale;

    private LocaleContext(
            Locale explicitLocale,
            Locale clientLocale,
            Locale serverLocale,
            boolean forceServerLocale) {
        this.explicitLocale = explicitLocale;
        this.clientLocale = clientLocale;
        this.serverLocale = Objects.requireNonNull(serverLocale, "serverLocale");
        this.forceServerLocale = forceServerLocale;
    }

    public static LocaleContext of(
            Locale explicitLocale,
            Locale clientLocale,
            Locale serverLocale,
            boolean forceServerLocale) {
        return new LocaleContext(
                explicitLocale, clientLocale, serverLocale, forceServerLocale);
    }

    public Optional<Locale> explicitLocale() {
        return Optional.ofNullable(explicitLocale);
    }

    public Optional<Locale> clientLocale() {
        return Optional.ofNullable(clientLocale);
    }

    public Locale serverLocale() {
        return serverLocale;
    }

    public boolean forceServerLocale() {
        return forceServerLocale;
    }
}
