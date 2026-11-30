// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.text;

import java.util.Objects;
import net.kyori.adventure.text.Component;

/** Immutable boss bar content without a live platform handle. */
public final class TextBossBar {
    public enum Color {
        PINK,
        BLUE,
        RED,
        GREEN,
        YELLOW,
        PURPLE,
        WHITE
    }

    public enum Overlay {
        PROGRESS,
        NOTCHED_6,
        NOTCHED_10,
        NOTCHED_12,
        NOTCHED_20
    }

    private final Component name;
    private final float progress;
    private final Color color;
    private final Overlay overlay;

    private TextBossBar(Component name, float progress, Color color, Overlay overlay) {
        this.name = Objects.requireNonNull(name, "name");
        if (!Float.isFinite(progress) || progress < 0.0F || progress > 1.0F) {
            throw new IllegalArgumentException("progress must be finite and between 0 and 1");
        }
        this.progress = progress;
        this.color = Objects.requireNonNull(color, "color");
        this.overlay = Objects.requireNonNull(overlay, "overlay");
    }

    public static TextBossBar of(
            Component name, float progress, Color color, Overlay overlay) {
        return new TextBossBar(name, progress, color, overlay);
    }

    public Component name() {
        return name;
    }

    public float progress() {
        return progress;
    }

    public Color color() {
        return color;
    }

    public Overlay overlay() {
        return overlay;
    }
}
