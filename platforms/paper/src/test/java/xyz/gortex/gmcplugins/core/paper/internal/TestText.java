// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.paper.internal;

import java.util.Arrays;
import net.kyori.adventure.text.Component;
import xyz.gortex.gmcplugins.core.localization.LocalizationService;
import xyz.gortex.gmcplugins.core.localization.LocalizedMessage;
import xyz.gortex.gmcplugins.core.localization.MessageArguments;
import xyz.gortex.gmcplugins.core.localization.MessageKey;
import xyz.gortex.gmcplugins.core.paper.internal.text.PaperMessenger;
import xyz.gortex.gmcplugins.core.paper.internal.text.PaperText;
import xyz.gortex.gmcplugins.core.text.TextLocalizationService;

/** Localization fakes that render a message as its key. */
public final class TestText {
    private TestText() {
        throw new AssertionError("No instances");
    }

    public static LocalizationService plain() {
        return Fakes.of(LocalizationService.class)
                .on("renderPlain", args -> key(args[0]))
                .build();
    }

    public static TextLocalizationService text() {
        return Fakes.of(TextLocalizationService.class)
                .on("render", args -> Component.text(key(args[0])))
                .on("renderLines", args -> Arrays.asList(
                        Component.text(key(args[0]) + "#1"), Component.text(key(args[0]) + "#2")))
                .build();
    }

    public static PaperMessenger messenger() {
        return new PaperMessenger(plain(), text(), new PaperText());
    }

    public static LocalizedMessage message(String key) {
        return LocalizedMessage.of(MessageKey.of("g-test", key), MessageArguments.empty());
    }

    private static String key(Object message) {
        return ((LocalizedMessage) message).key().value();
    }
}
