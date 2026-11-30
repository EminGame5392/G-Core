// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.smoke;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.java.JavaPlugin;
import xyz.gortex.gmcplugins.core.GCoreApi;
import xyz.gortex.gmcplugins.core.GCoreServiceKeys;
import xyz.gortex.gmcplugins.core.command.ArgumentType;
import xyz.gortex.gmcplugins.core.command.CommandDefinition;
import xyz.gortex.gmcplugins.core.command.CommandHandler;
import xyz.gortex.gmcplugins.core.command.CommandNode;
import xyz.gortex.gmcplugins.core.command.CommandRegistration;
import xyz.gortex.gmcplugins.core.command.CommandResult;
import xyz.gortex.gmcplugins.core.command.SuggestionProvider;
import xyz.gortex.gmcplugins.core.config.ConfigurationService;
import xyz.gortex.gmcplugins.core.data.DatabaseDefinition;
import xyz.gortex.gmcplugins.core.data.DatabaseRegistration;
import xyz.gortex.gmcplugins.core.data.MigrationScript;
import xyz.gortex.gmcplugins.core.gui.GuiElement;
import xyz.gortex.gmcplugins.core.gui.GuiScope;
import xyz.gortex.gmcplugins.core.gui.GuiScreen;
import xyz.gortex.gmcplugins.core.gui.GuiSubject;
import xyz.gortex.gmcplugins.core.gui.GuiUpdate;
import xyz.gortex.gmcplugins.core.gui.ItemModel;
import xyz.gortex.gmcplugins.core.localization.LocalizedMessage;
import xyz.gortex.gmcplugins.core.localization.MessageArguments;
import xyz.gortex.gmcplugins.core.localization.MessageKey;
import xyz.gortex.gmcplugins.core.event.EventDispatch;
import xyz.gortex.gmcplugins.core.messaging.MessageCodec;
import xyz.gortex.gmcplugins.core.messaging.MessageTarget;
import xyz.gortex.gmcplugins.core.messaging.MessageType;
import xyz.gortex.gmcplugins.core.messaging.MessagingScope;
import xyz.gortex.gmcplugins.core.messaging.MessagingService;
import xyz.gortex.gmcplugins.core.permission.PermissionContexts;
import xyz.gortex.gmcplugins.core.permission.PermissionRequest;
import xyz.gortex.gmcplugins.core.permission.PermissionService;
import xyz.gortex.gmcplugins.core.permission.PermissionSubject;
import xyz.gortex.gmcplugins.core.permission.PermissionSubjectType;
import xyz.gortex.gmcplugins.core.scheduler.EntityTarget;
import xyz.gortex.gmcplugins.core.scheduler.SchedulerScope;
import xyz.gortex.gmcplugins.core.scheduler.TaskHandle;

/**
 * Stand-only consumer of G-Core. Every check writes a {@code SMOKE} log line that the
 * stand script compares with expected values. Commands are run from the console.
 */
public final class SmokePlugin extends JavaPlugin {
    private static final String NAMESPACE = "g-smoke";
    /** Payload is a decimal counter; the codec writes {@code {"n":<value>}}. */
    private static final MessageCodec<Integer> NUMBER = new MessageCodec<Integer>() {
        @Override public String encode(Integer value) { return "{\"n\":" + value + "}"; }

        @Override public Integer decode(String json) {
            return Integer.valueOf(json.replaceAll("[^0-9]", ""));
        }
    };
    private static final MessageType<Integer> PING = MessageType.of("gsmoke", "ping", 1, NUMBER);
    private MessagingService messaging;
    private MessagingScope network;
    private CommandRegistration registration;
    private SchedulerScope scheduler;
    private GuiScope gui;
    private PermissionService permissions;
    private volatile DatabaseRegistration database;

    @Override
    public void onEnable() {
        RegisteredServiceProvider<GCoreApi> provider =
                getServer().getServicesManager().getRegistration(GCoreApi.class);
        if (provider == null) {
            log("ERROR G-Core API is not published");
            return;
        }
        GCoreApi api = provider.getProvider();
        installLocale();
        permissions = api.services().require(GCoreServiceKeys.PERMISSIONS);
        scheduler = api.services().require(GCoreServiceKeys.SCHEDULER).openScope(NAMESPACE);
        reloadLocale(api.services().require(GCoreServiceKeys.CONFIGURATION), 1);
        gui = api.services().require(GCoreServiceKeys.GUI).openScope(NAMESPACE);
        registration = api.services().require(GCoreServiceKeys.COMMANDS).register(definition());
        openMessaging(api);
        openDatabase(api);
        log("enabled");
    }

    @Override
    public void onDisable() {
        if (registration != null) registration.close();
        if (gui != null) closeQuietly(gui);
        if (scheduler != null) closeQuietly(scheduler);
        if (network != null) closeQuietly(network);
        if (database != null) database.close();
        log("disabled");
    }

    /**
     * A reload is rejected while another one runs, for example G-Core's own initial load
     * right after enable. The consumer retries a bounded number of times.
     */
    private void reloadLocale(ConfigurationService configurations, int attempt) {
        configurations.reloadAll().whenComplete((result, failure) -> {
            boolean applied = failure == null && result.applied();
            String code = failure != null ? failure.toString()
                    : result.problem().map(problem -> problem.code()).orElse("none");
            log("locale reload attempt=" + attempt + " applied=" + applied + " problem=" + code);
            if (!applied && attempt < 10 && !scheduler.closed()) {
                scheduler.async().schedule(Duration.ofMillis(500), execution ->
                        reloadLocale(configurations, attempt + 1));
            }
        });
    }

    /**
     * Opens the default SQLite storage, counts enables across restarts and logs the thread
     * that completed the work: it must not be the server thread.
     */
    private void openDatabase(GCoreApi api) {
        DatabaseDefinition definition = DatabaseDefinition.builder("gsmoke")
                .migration(1, "enable counter", MigrationScript.common(
                        "CREATE TABLE gsmoke_enables (id INTEGER PRIMARY KEY, at BIGINT NOT NULL)"))
                .build();
        api.services().require(GCoreServiceKeys.DATABASE).open(definition)
                .thenCompose(storage -> {
                    database = storage;
                    return storage.transaction(session -> {
                        try (java.sql.PreparedStatement insert = session.connection().prepareStatement(
                                "INSERT INTO " + session.table("enables") + " (at) VALUES (?)")) {
                            insert.setLong(1, System.currentTimeMillis());
                            insert.executeUpdate();
                        }
                        try (java.sql.Statement count = session.connection().createStatement();
                                java.sql.ResultSet rows = count.executeQuery(
                                        "SELECT COUNT(*) FROM " + session.table("enables"))) {
                            rows.next();
                            return session.dialect() + " enables=" + rows.getInt(1);
                        }
                    });
                })
                .whenComplete((result, failure) -> log(failure == null
                        ? "database " + result + " primary=" + Bukkit.isPrimaryThread()
                        : "database failed " + failure));
    }

    private void installLocale() {
        Path target = getDataFolder().toPath().getParent()
                .resolve("G-Core").resolve("locales").resolve(NAMESPACE).resolve("ru_RU.yml");
        try (InputStream input = getResource("smoke-ru_RU.yml")) {
            Files.createDirectories(target.getParent());
            Files.copy(input, target, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    private CommandDefinition definition() {
        List<CommandNode> children = Arrays.asList(
                literal("status", (invocation, arguments) -> done("smoke.ok", "status subject="
                        + invocation.subject().type() + " primary=" + Bukkit.isPrimaryThread())),
                literal("timer", (invocation, arguments) -> timers()),
                literal("gui", (invocation, arguments) -> openGui()),
                literal("click11", (invocation, arguments) -> click(11, ClickType.LEFT)),
                literal("click13", (invocation, arguments) -> click(13, ClickType.LEFT)),
                literal("click15", (invocation, arguments) -> click(15, ClickType.RIGHT)),
                literal("clickbottom", (invocation, arguments) -> clickBottom()),
                literal("drag", (invocation, arguments) -> drag()),
                literal("playerclose", (invocation, arguments) -> playerClose()),
                literal("perm", (invocation, arguments) -> permission()),
                literal("msg", (invocation, arguments) -> messagingRoundTrip()));
        CommandNode root = node("gsmoke", children, "g-smoke.use", null);
        return new CommandDefinition() {
            @Override public String namespace() { return NAMESPACE; }
            @Override public String name() { return "gsmoke"; }
            @Override public Set<String> aliases() { return Collections.singleton("gsm"); }
            @Override public CommandNode root() { return root; }
        };
    }

    private CompletableFuture<CommandResult> timers() {
        AtomicInteger runs = new AtomicInteger();
        TaskHandle repeating = scheduler.global().repeat(Duration.ZERO, Duration.ofMillis(500), execution ->
                log("timer run " + runs.incrementAndGet() + " primary=" + Bukkit.isPrimaryThread()));
        scheduler.global().schedule(Duration.ofSeconds(3), execution -> {
            boolean cancelled = repeating.cancel();
            int seen = runs.get();
            log("timer cancelled=" + cancelled + " runs=" + seen + " status=" + repeating.status());
            scheduler.global().schedule(Duration.ofSeconds(2), later ->
                    log("timer after-cancel runs=" + runs.get() + " stable=" + (runs.get() == seen)));
        });
        TaskHandle never = scheduler.global().schedule(Duration.ofSeconds(1), execution ->
                log("ERROR cancelled delayed task ran"));
        log("delayed cancel=" + never.cancel() + " status=" + never.status());
        scheduler.async().execute(execution -> log("async primary=" + Bukkit.isPrimaryThread()
                + " thread=" + Thread.currentThread().getName()));
        Player player = firstPlayer();
        if (player != null) {
            scheduler.entity(EntityTarget.of(player.getUniqueId())).execute(execution ->
                    log("entity task primary=" + Bukkit.isPrimaryThread()));
        }
        TaskHandle missing = scheduler.entity(EntityTarget.of(java.util.UUID.randomUUID()))
                .execute(execution -> log("ERROR task for missing entity ran"));
        log("missing entity status=" + missing.status());
        return done("smoke.timer", "timers scheduled");
    }

    private CompletableFuture<CommandResult> openGui() {
        Player player = firstPlayer();
        if (player == null) return done("smoke.no-player", "gui no player");
        gui.open(GuiSubject.of(player.getUniqueId(), player.getName()), mainScreen())
                .whenComplete((result, failure) -> log("gui open status="
                        + (failure != null ? "EXCEPTION " + failure : result.status())));
        return done("smoke.gui.opened", "gui requested");
    }

    private GuiScreen mainScreen() {
        Map<Integer, GuiElement> elements = new LinkedHashMap<Integer, GuiElement>();
        elements.put(11, GuiElement.of(item("minecraft:barrier", "smoke.gui.close", false), interaction -> {
            log("gui action slot=" + interaction.slot() + " type=" + interaction.type()
                    + " primary=" + Bukkit.isPrimaryThread());
            return CompletableFuture.completedFuture(GuiUpdate.close());
        }));
        elements.put(13, GuiElement.of(item("minecraft:emerald", "smoke.gui.next", false), interaction -> {
            log("gui action slot=" + interaction.slot() + " type=" + interaction.type());
            return CompletableFuture.completedFuture(GuiUpdate.replace(secondScreen()));
        }));
        elements.put(15, GuiElement.of(ItemModel.of("minecraft:diamond", 3, message("smoke.gui.info"),
                Collections.singletonList(message("smoke.gui.lore")), true, 7), interaction -> {
            log("gui action slot=" + interaction.slot() + " type=" + interaction.type());
            return CompletableFuture.completedFuture(GuiUpdate.noChange());
        }));
        return GuiScreen.of("smoke-main", 27, message("smoke.gui.title"), elements,
                drag -> {
                    log("gui drag slots=" + drag.slots());
                    return CompletableFuture.completedFuture(GuiUpdate.noChange());
                },
                close -> log("gui closed reason=" + close.reason() + " revision=" + close.revision()));
    }

    private GuiScreen secondScreen() {
        Map<Integer, GuiElement> elements = new HashMap<Integer, GuiElement>();
        elements.put(11, GuiElement.of(item("minecraft:barrier", "smoke.gui.close", false), interaction -> {
            log("gui second action slot=" + interaction.slot());
            return CompletableFuture.completedFuture(GuiUpdate.close());
        }));
        return GuiScreen.of("smoke-second", 54, message("smoke.gui.second"), elements, null,
                close -> log("gui second closed reason=" + close.reason()));
    }

    private CompletableFuture<CommandResult> click(int slot, ClickType type) {
        Player player = firstPlayer();
        if (player == null) return done("smoke.no-player", "click no player");
        InventoryView view = player.getOpenInventory();
        InventoryClickEvent event = new InventoryClickEvent(view, InventoryType.SlotType.CONTAINER, slot, type,
                InventoryAction.PICKUP_ALL);
        Bukkit.getPluginManager().callEvent(event);
        log("click slot=" + slot + " cancelled=" + event.isCancelled() + " result=" + event.getResult()
                + " top=" + view.getTopInventory().getSize());
        return done("smoke.ok", "click fired");
    }

    private CompletableFuture<CommandResult> clickBottom() {
        Player player = firstPlayer();
        if (player == null) return done("smoke.no-player", "click no player");
        InventoryView view = player.getOpenInventory();
        int raw = view.getTopInventory().getSize() + 5;
        InventoryClickEvent event = new InventoryClickEvent(view, InventoryType.SlotType.CONTAINER, raw,
                ClickType.SHIFT_LEFT, InventoryAction.MOVE_TO_OTHER_INVENTORY);
        Bukkit.getPluginManager().callEvent(event);
        log("click bottom raw=" + raw + " cancelled=" + event.isCancelled() + " result=" + event.getResult());
        return done("smoke.ok", "bottom click fired");
    }

    private CompletableFuture<CommandResult> drag() {
        Player player = firstPlayer();
        if (player == null) return done("smoke.no-player", "drag no player");
        InventoryView view = player.getOpenInventory();
        Map<Integer, ItemStack> slots = new HashMap<Integer, ItemStack>();
        int bottom = view.getTopInventory().getSize() + 2;
        for (int slot : new int[] {4, 2, bottom}) slots.put(slot, new ItemStack(Material.STONE));
        InventoryDragEvent event = new InventoryDragEvent(view, null, new ItemStack(Material.STONE), false, slots);
        Bukkit.getPluginManager().callEvent(event);
        log("drag cancelled=" + event.isCancelled() + " result=" + event.getResult());
        return done("smoke.ok", "drag fired");
    }

    private CompletableFuture<CommandResult> playerClose() {
        Player player = firstPlayer();
        if (player == null) return done("smoke.no-player", "close no player");
        player.closeInventory();
        return done("smoke.ok", "inventory closed");
    }

    private CompletableFuture<CommandResult> permission() {
        Player player = firstPlayer();
        if (player != null) {
            log("perm player=" + permissions.check(PermissionRequest.of(PermissionSubject.of(
                    PermissionSubjectType.PLAYER, player.getName(), player.getUniqueId()), "g-smoke.use",
                    PermissionContexts.empty())).value() + " bukkit=" + player.hasPermission("g-smoke.use"));
        }
        log("perm console=" + permissions.check(PermissionRequest.of(PermissionSubject.of(
                PermissionSubjectType.CONSOLE, "CONSOLE", null), "g-smoke.use", PermissionContexts.empty())).value());
        return done("smoke.ok", "permissions checked");
    }

    /** Loopback by default: the listener runs on the server thread, the responder off it. */
    private void openMessaging(GCoreApi api) {
        messaging = api.services().require(GCoreServiceKeys.MESSAGING);
        network = messaging.openScope(NAMESPACE);
        network.listen(PING, EventDispatch.GLOBAL, (context, value) -> log("msg event n=" + value
                + " from=" + context.sourceServerId() + " primary=" + Bukkit.isPrimaryThread()));
        network.respond(PING, PING, EventDispatch.ASYNC, (context, value) -> {
            log("msg request n=" + value + " primary=" + Bukkit.isPrimaryThread());
            return CompletableFuture.completedFuture(value + 1);
        });
    }

    private CompletableFuture<CommandResult> messagingRoundTrip() {
        log("msg status=" + messaging.status() + " server=" + messaging.serverId().orElse("none"));
        network.send(MessageTarget.broadcast(), PING, 1).whenComplete((ignored, failure) ->
                log("msg sent failure=" + (failure == null ? "none" : failure.getClass().getSimpleName())));
        network.request(messaging.serverId().orElse("server"), PING, 41, PING, Duration.ofSeconds(2))
                .whenComplete((value, failure) -> log(failure == null ? "msg response n=" + value
                        : "msg response failed " + failure));
        return done("smoke.ok", "msg started");
    }

    private CompletableFuture<CommandResult> done(String key, String logLine) {
        log(logLine);
        return CompletableFuture.completedFuture(CommandResult.success(message(key)));
    }

    private static Player firstPlayer() {
        for (Player player : Bukkit.getOnlinePlayers()) return player;
        return null;
    }

    private static ItemModel item(String material, String key, boolean glint) {
        return ItemModel.of(material, 1, message(key), Collections.<LocalizedMessage>emptyList(), glint, null);
    }

    private static LocalizedMessage message(String key) {
        return LocalizedMessage.of(MessageKey.of(NAMESPACE, key), MessageArguments.empty());
    }

    private static CommandNode literal(String name, CommandHandler handler) {
        return node(name, Collections.<CommandNode>emptyList(), null, handler);
    }

    private static CommandNode node(String name, List<CommandNode> children, String permission,
            CommandHandler handler) {
        return new CommandNode() {
            @Override public String name() { return name; }
            @Override public Optional<ArgumentType<?>> argumentType() { return Optional.empty(); }
            @Override public boolean optional() { return false; }
            @Override public List<CommandNode> children() { return children; }
            @Override public Optional<String> permission() { return Optional.ofNullable(permission); }
            @Override public Optional<CommandHandler> handler() { return Optional.ofNullable(handler); }
            @Override public Optional<SuggestionProvider> suggestionProvider() { return Optional.empty(); }
        };
    }

    private void closeQuietly(AutoCloseable closeable) {
        try {
            closeable.close();
        } catch (Exception failure) {
            log("ERROR close failed " + failure);
        }
    }

    private void log(String line) {
        getLogger().info("SMOKE " + line);
    }
}
