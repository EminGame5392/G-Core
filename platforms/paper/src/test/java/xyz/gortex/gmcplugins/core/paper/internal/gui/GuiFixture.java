// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.paper.internal.gui;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Server;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemFactory;
import org.bukkit.inventory.meta.ItemMeta;
import xyz.gortex.gmcplugins.core.gui.GuiElement;
import xyz.gortex.gmcplugins.core.gui.GuiScreen;
import xyz.gortex.gmcplugins.core.gui.GuiSubject;
import xyz.gortex.gmcplugins.core.gui.ItemModel;
import xyz.gortex.gmcplugins.core.gui.spi.GuiEventSink;
import xyz.gortex.gmcplugins.core.gui.spi.GuiView;
import xyz.gortex.gmcplugins.core.paper.internal.Fakes;
import xyz.gortex.gmcplugins.core.paper.internal.TestText;

/** Bukkit fakes for GUI tests: inventories, players with an open view, and item metas. */
final class GuiFixture {
    static final List<ItemMeta> METAS = Collections.synchronizedList(new ArrayList<ItemMeta>());
    private static boolean installed;

    final Map<UUID, FakePlayer> players = new HashMap<UUID, FakePlayer>();
    final List<Inventory> created = new ArrayList<Inventory>();
    final List<String> failures = new ArrayList<String>();
    RuntimeException createFailure;
    final Server server = Fakes.of(Server.class)
            .on("getPlayer", args -> {
                FakePlayer player = players.get(args[0]);
                return player == null ? null : player.player;
            })
            .on("createInventory", args -> {
                if (createFailure != null) throw createFailure;
                Inventory inventory = inventory((InventoryHolder) args[0], ((Integer) args[1]).intValue());
                created.add(inventory);
                return inventory;
            })
            .build();

    /** Installs the static Bukkit server once per JVM; ItemStack needs its item factory. */
    static synchronized void installBukkit() {
        if (installed) return;
        ItemFactory factory = Fakes.of(ItemFactory.class)
                .on("getItemMeta", args -> {
                    ItemMeta[] self = new ItemMeta[1];
                    self[0] = Fakes.of(ItemMeta.class).on("clone", ignored -> self[0]).build();
                    METAS.add(self[0]);
                    return self[0];
                })
                .returning("isApplicable", true)
                .on("asMetaFor", args -> args[0])
                .on("updateMaterial", args -> args[1])
                .build();
        Bukkit.setServer(Fakes.of(Server.class)
                .returning("getLogger", Logger.getLogger("g-core-test"))
                .returning("getName", "FakeBukkit").returning("getVersion", "test")
                .returning("getBukkitVersion", "1.16.5-R0.1-SNAPSHOT")
                .returning("getItemFactory", factory)
                .build());
        installed = true;
    }

    PaperGuiBackend backend() {
        return new PaperGuiBackend(server, TestText.text(), new xyz.gortex.gmcplugins.core.paper.internal.text.PaperText(),
                new ItemRenderer(TestText.text(), new xyz.gortex.gmcplugins.core.paper.internal.text.PaperText()),
                (message, failure) -> failures.add(message));
    }

    FakePlayer player() {
        FakePlayer player = new FakePlayer(UUID.randomUUID());
        players.put(player.id, player);
        return player;
    }

    static GuiView view(UUID session, long revision, FakePlayer player, String title, int size) {
        Map<Integer, GuiElement> elements = new HashMap<Integer, GuiElement>();
        elements.put(Integer.valueOf(0), GuiElement.of(ItemModel.of("minecraft:stone", 1,
                TestText.message("stone"), Collections.emptyList(), false, null), null));
        return GuiView.of(session, revision, GuiSubject.of(player.id, "Steve"),
                GuiScreen.of("test", size, TestText.message(title), elements, null, null));
    }

    static Inventory inventory(InventoryHolder holder, int size) {
        return Fakes.of(Inventory.class)
                .returning("getHolder", holder)
                .returning("getSize", Integer.valueOf(size))
                .build();
    }

    static GuiEventSink sink() {
        return Fakes.of(GuiEventSink.class).build();
    }

    /** Player whose open view follows openInventory/closeInventory. */
    final class FakePlayer {
        final UUID id;
        boolean online = true;
        boolean refuseOpen;
        final Inventory bottom = inventory(null, 36);
        InventoryView view;
        final Player player;

        FakePlayer(UUID id) {
            this.id = id;
            player = Fakes.of(Player.class)
                    .returning("getUniqueId", id)
                    .on("isOnline", args -> Boolean.valueOf(online))
                    .returning("getLocale", "ru_ru")
                    .on("openInventory", args -> {
                        if (refuseOpen) return null;
                        view = new TestView((Inventory) args[0], bottom, this);
                        return view;
                    })
                    .on("getOpenInventory", args -> view == null ? new TestView(inventory(null, 5), bottom, this) : view)
                    .on("closeInventory", args -> {
                        view = null;
                        return null;
                    })
                    .build();
        }
    }

    /** Concrete inventory view for event construction. */
    static final class TestView extends InventoryView {
        private final Inventory top;
        private final Inventory bottom;
        private final FakePlayer owner;

        TestView(Inventory top, Inventory bottom, FakePlayer owner) {
            this.top = top;
            this.bottom = bottom;
            this.owner = owner;
        }

        @Override public Inventory getTopInventory() { return top; }
        @Override public Inventory getBottomInventory() { return bottom; }
        @Override public HumanEntity getPlayer() { return owner.player; }
        @Override public InventoryType getType() { return InventoryType.CHEST; }
        @Override public String getTitle() { return "title"; }
    }

    static Material material(String id) {
        return ItemRenderer.material(id);
    }
}
