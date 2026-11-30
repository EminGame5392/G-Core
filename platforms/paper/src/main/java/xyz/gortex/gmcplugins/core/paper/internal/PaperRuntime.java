// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.paper.internal;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import org.bukkit.Server;
import org.bukkit.event.HandlerList;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.ServicePriority;
import xyz.gortex.gmcplugins.core.GCoreApi;
import xyz.gortex.gmcplugins.core.command.internal.DefaultCommandService;
import xyz.gortex.gmcplugins.core.config.ConfigurationRegistration;
import xyz.gortex.gmcplugins.core.config.ReloadResult;
import xyz.gortex.gmcplugins.core.config.internal.DefaultConfigurationService;
import xyz.gortex.gmcplugins.core.data.internal.DataModule;
import xyz.gortex.gmcplugins.core.data.internal.DataSettings;
import xyz.gortex.gmcplugins.core.data.internal.DataSettingsSchema;
import xyz.gortex.gmcplugins.core.data.internal.DefaultDatabaseService;
import xyz.gortex.gmcplugins.core.data.internal.SecretResolver;
import xyz.gortex.gmcplugins.core.event.internal.EventsModule;
import xyz.gortex.gmcplugins.core.gui.internal.GuiModule;
import xyz.gortex.gmcplugins.core.localization.internal.DefaultLocalizationService;
import xyz.gortex.gmcplugins.core.messaging.internal.MessagingModule;
import xyz.gortex.gmcplugins.core.messaging.internal.MessagingSettings;
import xyz.gortex.gmcplugins.core.messaging.internal.MessagingSettingsSchema;
import xyz.gortex.gmcplugins.core.messaging.redis.internal.RedisTransportFactory;
import xyz.gortex.gmcplugins.core.paper.internal.command.BridgingCommandService;
import xyz.gortex.gmcplugins.core.paper.internal.command.BukkitCommandRegistrar;
import xyz.gortex.gmcplugins.core.paper.internal.command.TabCompleteListener;
import xyz.gortex.gmcplugins.core.paper.internal.data.PaperDatabases;
import xyz.gortex.gmcplugins.core.paper.internal.gui.GuiInventoryListener;
import xyz.gortex.gmcplugins.core.paper.internal.gui.ItemRenderer;
import xyz.gortex.gmcplugins.core.paper.internal.gui.PaperGuiBackend;
import xyz.gortex.gmcplugins.core.paper.internal.locale.FileLocalePackRepository;
import xyz.gortex.gmcplugins.core.paper.internal.messaging.PaperMessaging;
import xyz.gortex.gmcplugins.core.paper.internal.permission.BukkitPermissionProvider;
import xyz.gortex.gmcplugins.core.paper.internal.scheduler.BoundedAsyncExecutor;
import xyz.gortex.gmcplugins.core.paper.internal.scheduler.BukkitMainThread;
import xyz.gortex.gmcplugins.core.paper.internal.scheduler.BukkitTargetPresence;
import xyz.gortex.gmcplugins.core.paper.internal.scheduler.MainThreadExecutor;
import xyz.gortex.gmcplugins.core.paper.internal.scheduler.PaperSchedulerBackend;
import xyz.gortex.gmcplugins.core.paper.internal.text.PaperMessenger;
import xyz.gortex.gmcplugins.core.paper.internal.text.PaperText;
import xyz.gortex.gmcplugins.core.permission.PermissionProviderRegistration;
import xyz.gortex.gmcplugins.core.permission.internal.DefaultPermissionService;
import xyz.gortex.gmcplugins.core.platform.GCoreBootstrap;
import xyz.gortex.gmcplugins.core.platform.PlatformContext;
import xyz.gortex.gmcplugins.core.platform.PlatformIdentity;
import xyz.gortex.gmcplugins.core.result.GCoreProblem;
import xyz.gortex.gmcplugins.core.runtime.reload.ReloadCoordinator;
import xyz.gortex.gmcplugins.core.runtime.reload.RuntimeRevision;
import xyz.gortex.gmcplugins.core.scheduler.internal.SchedulerModule;

/**
 * Assembles G-Core on Paper/Purpur 1.16.5 and owns the shutdown order. Start and close
 * run on the server thread from {@code onEnable}/{@code onDisable}.
 */
public final class PaperRuntime implements AutoCloseable {
    static final Duration ASYNC_SHUTDOWN = Duration.ofSeconds(5);

    private final Plugin plugin;
    private final JulPlatformLogger logger;
    private final BoundedAsyncExecutor async;
    private final BukkitCommandRegistrar registrar;
    private final PaperGuiBackend gui;
    private final GCoreBootstrap bootstrap;
    private final GCoreApi api;
    private volatile CompletionStage<ReloadResult> initialReload;
    private boolean closed;

    private PaperRuntime(Plugin plugin) {
        this.plugin = plugin;
        Server server = plugin.getServer();
        logger = new JulPlatformLogger(plugin.getLogger());
        BiConsumer<String, Throwable> failures = logger::warn;
        Consumer<GCoreProblem> problems = logger::problem;
        int threads = Math.max(2, Math.min(4, Runtime.getRuntime().availableProcessors()));
        async = new BoundedAsyncExecutor(threads, 1024, 4096, failures);
        try {
            BukkitMainThread mainThread = new BukkitMainThread(server, plugin);
            MainThreadExecutor mainExecutor = new MainThreadExecutor(mainThread);
            Path data = plugin.getDataFolder().toPath();
            ReloadCoordinator coordinator = new ReloadCoordinator(RuntimeRevision.empty());

            DefaultConfigurationService configurations =
                    new DefaultConfigurationService(data.resolve("configs"), async, coordinator);
            try {
                PaperDatabases.writeDefaultSettings(data.resolve("configs"));
                PaperMessaging.writeDefaultSettings(data.resolve("configs"));
            } catch (IOException failure) {
                throw new UncheckedIOException("Cannot write default files in configs/gcore", failure);
            }
            ConfigurationRegistration<DataSettings> databaseSettings =
                    configurations.register(DataSettingsSchema.definition());
            SecretResolver secrets = PaperDatabases.secrets(data.resolve("secrets"));
            DefaultDatabaseService databases = new DefaultDatabaseService(
                    () -> initialReload.thenApply(ignored -> databaseSettings.snapshot().value()),
                    PaperDatabases.drivers(PaperRuntime.class.getClassLoader()), secrets, data, problems);
            // Messaging starts during bootstrap, before initialReload exists; settings are read once
            // the first reload finishes. Changes to messaging.yml take effect after a restart.
            ConfigurationRegistration<MessagingSettings> messagingSettings =
                    configurations.register(MessagingSettingsSchema.definition());
            CompletableFuture<MessagingSettings> messagingReady = new CompletableFuture<MessagingSettings>();
            PaperMessaging.Presence presence = new PaperMessaging.Presence();
            presence.seed(server.getOnlinePlayers());
            DefaultLocalizationService localization = new DefaultLocalizationService(async, coordinator,
                    new FileLocalePackRepository(data.resolve("locales"), FileLocalePackRepository.bundled(
                            PaperRuntime.class.getClassLoader(), "g-core/ru_RU")),
                    message -> logger.warn("G-Core localization: " + message, null));
            DefaultPermissionService permissions = new DefaultPermissionService(problems);
            PermissionProviderRegistration bukkitPermissions =
                    permissions.register(new BukkitPermissionProvider(server));

            PaperText text = new PaperText();
            PaperMessenger messenger = new PaperMessenger(localization, localization, text);
            registrar = new BukkitCommandRegistrar(server, plugin, mainExecutor, failures);
            DefaultCommandService runtimeCommands = new DefaultCommandService(
                    permissions, localization, mainExecutor, async, async::timeout);
            BridgingCommandService commands =
                    new BridgingCommandService(runtimeCommands, registrar, failures);
            registrar.bind(commands, messenger);

            gui = new PaperGuiBackend(server, localization, text,
                    new ItemRenderer(localization, text), failures);
            List<AutoCloseable> owned = new ArrayList<AutoCloseable>();
            owned.add(configurations::close);
            owned.add(localization::close);
            owned.add(bukkitPermissions::close);
            bootstrap = new GCoreBootstrap(context(server, plugin), Arrays.asList(
                    new CoreServicesModule(configurations, localization, permissions, commands, owned),
                    new SchedulerModule(new PaperSchedulerBackend(
                            mainThread, async, new BukkitTargetPresence(server)), problems),
                    new GuiModule(gui, async, problems),
                    new DataModule(databases),
                    new EventsModule(async, problems),
                    new MessagingModule(() -> messagingReady, async, presence, new RedisTransportFactory(),
                            secrets::resolve, problems)));
            api = bootstrap.start();

            server.getPluginManager().registerEvents(presence, plugin);
            server.getPluginManager().registerEvents(new GuiInventoryListener(gui, failures), plugin);
            server.getPluginManager().registerEvents(new TabCompleteListener(registrar), plugin);
            initialReload = configurations.reloadAll();
            initialReload.whenComplete((result, failure) -> {
                if (failure != null) {
                    messagingReady.completeExceptionally(failure);
                } else {
                    messagingReady.complete(messagingSettings.snapshot().value());
                }
                if (failure != null) {
                    logger.warn("G-Core initial reload failed", failure);
                } else if (!result.applied()) {
                    logger.warn("G-Core initial reload rejected: "
                            + result.problem().map(GCoreProblem::code).orElse("unknown"), null);
                }
            });
        } catch (RuntimeException failure) {
            async.close(ASYNC_SHUTDOWN);
            throw failure;
        }
    }

    public static PaperRuntime start(Plugin plugin) {
        return new PaperRuntime(Objects.requireNonNull(plugin, "plugin"));
    }

    public GCoreApi api() {
        return api;
    }

    /** Initial configuration and locale load started during {@link #start}. */
    public CompletionStage<ReloadResult> initialReload() {
        return initialReload;
    }

    /**
     * Shutdown order: unpublish API and stop modules (GUI sessions finish, scheduler scopes
     * close), close remaining native inventories, remove commands, stop async workers.
     */
    @Override
    public void close() {
        if (closed) return;
        closed = true;
        try {
            bootstrap.close();
        } finally {
            int inventories = gui.closeAll();
            if (inventories > 0) logger.info("Closed " + inventories + " G-Core inventories on shutdown");
            registrar.close();
            HandlerList.unregisterAll(plugin);
            if (!async.close(ASYNC_SHUTDOWN)) {
                logger.warn("G-Core async tasks did not finish within " + ASYNC_SHUTDOWN.getSeconds() + "s", null);
            }
        }
    }

    private PlatformContext context(Server server, Plugin owner) {
        String name = server.getName().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9._-]", "-");
        return PlatformContext.of(PlatformIdentity.of(name.isEmpty() ? "paper" : name, server.getBukkitVersion()),
                logger, published -> {
                    server.getServicesManager().register(GCoreApi.class, published, owner, ServicePriority.Normal);
                    return () -> server.getServicesManager().unregister(GCoreApi.class, published);
                });
    }
}
