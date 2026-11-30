// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.paper.internal.command;

import com.destroystokyo.paper.event.server.AsyncTabCompleteEvent;
import java.util.ArrayList;
import java.util.Objects;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import xyz.gortex.gmcplugins.core.command.SuggestionResult;

/**
 * Answers Paper's asynchronous tab completion for G-Core commands. The event thread is
 * not the server thread, so waiting for the bounded suggestion deadline is allowed here.
 */
public final class TabCompleteListener implements Listener {
    /** Slightly above the 150 ms suggestion deadline enforced by the command runtime. */
    static final long WAIT_MILLIS = 200L;
    private final BukkitCommandRegistrar registrar;

    public TabCompleteListener(BukkitCommandRegistrar registrar) {
        this.registrar = Objects.requireNonNull(registrar, "registrar");
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onAsyncTabComplete(AsyncTabCompleteEvent event) {
        if (!event.isCommand() || event.isHandled()) return;
        CommandInput.Buffer buffer = CommandInput.parseBuffer(event.getBuffer());
        if (buffer == null) return;
        BridgedCommand command = registrar.find(buffer.label());
        if (command == null) return;
        SuggestionResult result;
        try {
            result = command.suggest(event.getSender(), buffer.args()).get(WAIT_MILLIS, TimeUnit.MILLISECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return;
        } catch (ExecutionException | TimeoutException | RuntimeException failure) {
            result = SuggestionResult.of(new ArrayList<String>());
        }
        event.setCompletions(new ArrayList<String>(result.suggestions()));
        event.setHandled(true);
    }
}
