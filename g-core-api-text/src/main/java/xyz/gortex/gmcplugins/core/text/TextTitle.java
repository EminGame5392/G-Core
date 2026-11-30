// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.text;

import java.time.Duration;
import java.util.Objects;
import net.kyori.adventure.text.Component;

/** Immutable title content and timings without a live audience. */
public final class TextTitle {
    private final Component title;
    private final Component subtitle;
    private final Duration fadeIn;
    private final Duration stay;
    private final Duration fadeOut;

    private TextTitle(
            Component title,
            Component subtitle,
            Duration fadeIn,
            Duration stay,
            Duration fadeOut) {
        this.title = Objects.requireNonNull(title, "title");
        this.subtitle = Objects.requireNonNull(subtitle, "subtitle");
        this.fadeIn = nonNegative(fadeIn, "fadeIn");
        this.stay = nonNegative(stay, "stay");
        this.fadeOut = nonNegative(fadeOut, "fadeOut");
    }

    public static TextTitle of(
            Component title,
            Component subtitle,
            Duration fadeIn,
            Duration stay,
            Duration fadeOut) {
        return new TextTitle(title, subtitle, fadeIn, stay, fadeOut);
    }

    public Component title() {
        return title;
    }

    public Component subtitle() {
        return subtitle;
    }

    public Duration fadeIn() {
        return fadeIn;
    }

    public Duration stay() {
        return stay;
    }

    public Duration fadeOut() {
        return fadeOut;
    }

    private static Duration nonNegative(Duration value, String field) {
        Duration checked = Objects.requireNonNull(value, field);
        if (checked.isNegative()) {
            throw new IllegalArgumentException(field + " must not be negative");
        }
        return checked;
    }
}
