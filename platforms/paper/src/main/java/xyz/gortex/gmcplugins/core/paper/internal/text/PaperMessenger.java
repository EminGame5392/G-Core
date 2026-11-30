// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.paper.internal.text;

import java.util.Collections;
import java.util.Objects;
import java.util.Optional;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import xyz.gortex.gmcplugins.core.command.CommandResult;
import xyz.gortex.gmcplugins.core.localization.LocalizationService;
import xyz.gortex.gmcplugins.core.localization.LocalizedMessage;
import xyz.gortex.gmcplugins.core.localization.MessageArgument;
import xyz.gortex.gmcplugins.core.localization.MessageArguments;
import xyz.gortex.gmcplugins.core.localization.MessageKey;
import xyz.gortex.gmcplugins.core.paper.internal.command.Senders;
import xyz.gortex.gmcplugins.core.result.GCoreProblem;
import xyz.gortex.gmcplugins.core.text.TextLocalizationService;

/** Renders localized messages for a Bukkit sender. Must be called on the server thread. */
public final class PaperMessenger {
    public static final String NAMESPACE = "g-core";
    private final LocalizationService plain;
    private final TextLocalizationService text;
    private final PaperText paperText;

    public PaperMessenger(LocalizationService plain, TextLocalizationService text, PaperText paperText) {
        this.plain = Objects.requireNonNull(plain, "plain");
        this.text = Objects.requireNonNull(text, "text");
        this.paperText = Objects.requireNonNull(paperText, "paperText");
    }

    public void send(CommandSender sender, LocalizedMessage message) {
        if (sender instanceof Player) {
            Player player = (Player) sender;
            player.spigot().sendMessage(paperText.chat(text.render(message, Senders.locale(player))));
        } else {
            sender.sendMessage(plain.renderPlain(message, Senders.locale(sender)));
        }
    }

    public void sendResult(CommandSender sender, CommandResult result) {
        Optional<LocalizedMessage> message = result.message();
        if (message.isPresent()) {
            send(sender, message.get());
            return;
        }
        Optional<GCoreProblem> problem = result.problem();
        if (!problem.isPresent()) return;
        send(sender, problemMessage(problem.get()));
        if (problem.get().correlationId().isPresent()) {
            send(sender, LocalizedMessage.of(MessageKey.of(NAMESPACE, "gcore.error.correlation"),
                    MessageArguments.of(Collections.singletonMap("id",
                            MessageArgument.plainText(problem.get().correlationId().get())))));
        }
    }

    /** Maps a problem to the G-Core message with the same key, or a generic message. */
    public static LocalizedMessage problemMessage(GCoreProblem problem) {
        MessageKey key;
        try {
            key = MessageKey.of(NAMESPACE, problem.messageKey());
        } catch (IllegalArgumentException invalid) {
            key = MessageKey.of(NAMESPACE, "gcore.error.unknown");
        }
        return LocalizedMessage.of(key, MessageArguments.empty());
    }
}
