// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.paper.internal.gui;

import java.util.ArrayList;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import org.bukkit.Server;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryView;
import xyz.gortex.gmcplugins.core.gui.GuiCloseReason;
import xyz.gortex.gmcplugins.core.gui.GuiElement;
import xyz.gortex.gmcplugins.core.gui.GuiScreen;
import xyz.gortex.gmcplugins.core.gui.spi.GuiBackend;
import xyz.gortex.gmcplugins.core.gui.spi.GuiBackendResult;
import xyz.gortex.gmcplugins.core.gui.spi.GuiBackendSession;
import xyz.gortex.gmcplugins.core.gui.spi.GuiEventSink;
import xyz.gortex.gmcplugins.core.gui.spi.GuiPlatformClose;
import xyz.gortex.gmcplugins.core.gui.spi.GuiView;
import xyz.gortex.gmcplugins.core.localization.LocaleContext;
import xyz.gortex.gmcplugins.core.paper.internal.text.Locales;
import xyz.gortex.gmcplugins.core.paper.internal.text.PaperText;
import xyz.gortex.gmcplugins.core.text.TextLocalizationService;

/**
 * Native chest inventories for G-Core sessions. The runtime calls {@link #open} and the
 * session methods from the entity queue, which on Paper 1.16.5 is the server thread.
 */
public final class PaperGuiBackend implements GuiBackend {
    private final Server server;
    private final TextLocalizationService text;
    private final PaperText paperText;
    private final ItemRenderer items;
    private final BiConsumer<String, Throwable> failures;
    private final Map<UUID, GuiInventoryHolder> open = new ConcurrentHashMap<UUID, GuiInventoryHolder>();

    public PaperGuiBackend(Server server, TextLocalizationService text, PaperText paperText,
            ItemRenderer items, BiConsumer<String, Throwable> failures) {
        this.server = Objects.requireNonNull(server, "server");
        this.text = Objects.requireNonNull(text, "text");
        this.paperText = Objects.requireNonNull(paperText, "paperText");
        this.items = Objects.requireNonNull(items, "items");
        this.failures = Objects.requireNonNull(failures, "failures");
    }

    @Override
    public GuiBackendResult open(GuiView view, GuiEventSink eventSink) {
        Player player = server.getPlayer(view.subject().playerId());
        if (player == null || !player.isOnline()) return GuiBackendResult.unavailable();
        try {
            GuiInventoryHolder holder = show(player, view, eventSink);
            if (holder == null) return GuiBackendResult.unavailable();
            open.put(view.sessionId(), holder);
            return GuiBackendResult.opened(new Session(view.sessionId()));
        } catch (RuntimeException failure) {
            failures.accept("G-Core GUI open failed", failure);
            return GuiBackendResult.failed();
        }
    }

    /** Holder of a G-Core inventory, or {@code null} for any other inventory. */
    public GuiInventoryHolder holder(Inventory inventory) {
        if (inventory == null) return null;
        Object holder = inventory.getHolder();
        return holder instanceof GuiInventoryHolder ? (GuiInventoryHolder) holder : null;
    }

    /** Reports a player-initiated close once; replaced or plugin-closed inventories are ignored. */
    public void playerClosed(GuiInventoryHolder holder) {
        if (holder.superseded() || !holder.finish()) return;
        open.remove(holder.sessionId(), holder);
        try {
            holder.sink().close(GuiPlatformClose.of(holder.revision(), GuiCloseReason.PLAYER));
        } catch (RuntimeException failure) {
            failures.accept("G-Core GUI close event failed", failure);
        }
    }

    public void playerQuit(UUID playerId) {
        for (GuiInventoryHolder holder : new ArrayList<GuiInventoryHolder>(open.values())) {
            if (holder.playerId().equals(playerId)) playerClosed(holder);
        }
    }

    /** Closes every still-open G-Core inventory; called on the server thread at shutdown. */
    public int closeAll() {
        int closed = 0;
        for (GuiInventoryHolder holder : new ArrayList<GuiInventoryHolder>(open.values())) {
            open.remove(holder.sessionId(), holder);
            holder.finish();
            if (closeNative(holder)) closed++;
        }
        return closed;
    }

    public int openSessions() {
        return open.size();
    }

    private GuiInventoryHolder show(Player player, GuiView view, GuiEventSink sink) {
        LocaleContext locale = Locales.forClient(player.getLocale());
        GuiScreen screen = view.screen();
        GuiInventoryHolder holder = new GuiInventoryHolder(
                view.sessionId(), player.getUniqueId(), sink, view.revision());
        String title = paperText.legacy(text.render(screen.title(), locale));
        Inventory inventory = server.createInventory(holder, screen.size(), title);
        holder.attach(inventory, title, screen.size());
        fill(inventory, screen, locale);
        InventoryView opened = player.openInventory(inventory);
        if (opened == null || holder(opened.getTopInventory()) != holder) {
            holder.finish();
            return null;
        }
        return holder;
    }

    private void fill(Inventory inventory, GuiScreen screen, LocaleContext locale) {
        inventory.clear();
        for (Map.Entry<Integer, GuiElement> entry : screen.elements().entrySet()) {
            inventory.setItem(entry.getKey().intValue(), items.render(entry.getValue().item(), locale));
        }
    }

    private boolean closeNative(GuiInventoryHolder holder) {
        Player player = server.getPlayer(holder.playerId());
        if (player == null || holder(player.getOpenInventory().getTopInventory()) != holder) return false;
        player.closeInventory();
        return true;
    }

    private final class Session implements GuiBackendSession {
        private final UUID sessionId;

        private Session(UUID sessionId) {
            this.sessionId = sessionId;
        }

        @Override
        public GuiBackendResult render(GuiView view) {
            GuiInventoryHolder current = open.get(sessionId);
            if (current == null || current.finished()) return GuiBackendResult.closed();
            Player player = server.getPlayer(current.playerId());
            if (player == null || !player.isOnline()) return GuiBackendResult.closed();
            try {
                LocaleContext locale = Locales.forClient(player.getLocale());
                GuiScreen screen = view.screen();
                String title = paperText.legacy(text.render(screen.title(), locale));
                if (screen.size() == current.size() && title.equals(current.title())) {
                    current.revision(view.revision());
                    fill(current.getInventory(), screen, locale);
                    return GuiBackendResult.applied();
                }
                current.supersede();
                GuiInventoryHolder replacement = show(player, view, current.sink());
                if (replacement == null) {
                    open.remove(sessionId, current);
                    current.finish();
                    return GuiBackendResult.closed();
                }
                current.finish();
                open.put(sessionId, replacement);
                return GuiBackendResult.applied();
            } catch (RuntimeException failure) {
                failures.accept("G-Core GUI render failed", failure);
                return GuiBackendResult.failed();
            }
        }

        @Override
        public GuiBackendResult close() {
            GuiInventoryHolder current = open.remove(sessionId);
            if (current == null) return GuiBackendResult.closed();
            current.finish();
            closeNative(current);
            return GuiBackendResult.closed();
        }
    }
}
