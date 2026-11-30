// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.text;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Duration;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import org.junit.jupiter.api.Test;
import xyz.gortex.gmcplugins.core.localization.MessageArgument;

class TextOutputModelTest {
    @Test
    void titleAndBossBarKeepImmutableOutputData() {
        Component title = Component.text("Title");
        TextTitle output = TextTitle.of(
                title,
                Component.text("Subtitle"),
                Duration.ofMillis(500),
                Duration.ofSeconds(3),
                Duration.ofMillis(500));
        TextBossBar bossBar = TextBossBar.of(
                title, 0.75F, TextBossBar.Color.GREEN, TextBossBar.Overlay.NOTCHED_10);

        assertSame(title, output.title());
        assertEquals("Subtitle", ((net.kyori.adventure.text.TextComponent) output.subtitle()).content());
        assertEquals(Duration.ofSeconds(3), output.stay());
        assertEquals(Duration.ofMillis(500), output.fadeIn());
        assertEquals(Duration.ofMillis(500), output.fadeOut());
        assertSame(title, bossBar.name());
        assertEquals(0.75F, bossBar.progress());
        assertEquals(TextBossBar.Color.GREEN, bossBar.color());
        assertEquals(TextBossBar.Overlay.NOTCHED_10, bossBar.overlay());
        assertThrows(
                IllegalArgumentException.class,
                () -> TextBossBar.of(title, 1.1F, TextBossBar.Color.RED,
                        TextBossBar.Overlay.PROGRESS));
    }

    @Test
    void trustedComponentArgumentKeepsStructuredComponent() {
        Component trusted = Component.text("Run").clickEvent(ClickEvent.runCommand("/rtp"));
        MessageArgument argument = ComponentMessageArgument.of(trusted);

        assertEquals(MessageArgument.Type.EXTENSION, argument.type());
        assertSame(trusted, ((ComponentMessageArgument) argument).component());
        assertEquals(TextLocalizationService.class, TextServiceKeys.LOCALIZATION.type());
    }
}
