// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.integration;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import xyz.gortex.gmcplugins.core.GCoreApi;
import xyz.gortex.gmcplugins.core.GCoreServiceKeys;
import xyz.gortex.gmcplugins.core.command.ArgumentType;
import xyz.gortex.gmcplugins.core.command.CommandDefinition;
import xyz.gortex.gmcplugins.core.command.CommandHandler;
import xyz.gortex.gmcplugins.core.command.CommandInvocation;
import xyz.gortex.gmcplugins.core.command.CommandNode;
import xyz.gortex.gmcplugins.core.command.CommandRegistration;
import xyz.gortex.gmcplugins.core.command.CommandResult;
import xyz.gortex.gmcplugins.core.command.CommandSubject;
import xyz.gortex.gmcplugins.core.command.CommandSubjectType;
import xyz.gortex.gmcplugins.core.command.SuggestionProvider;
import xyz.gortex.gmcplugins.core.command.internal.DefaultCommandService;
import xyz.gortex.gmcplugins.core.command.internal.SuggestionExecutor;
import xyz.gortex.gmcplugins.core.command.internal.argument.StandardArgumentTypes;
import xyz.gortex.gmcplugins.core.config.ConfigurationDefinition;
import xyz.gortex.gmcplugins.core.config.ConfigurationRegistration;
import xyz.gortex.gmcplugins.core.config.ReloadResult;
import xyz.gortex.gmcplugins.core.config.Schemas;
import xyz.gortex.gmcplugins.core.config.internal.DefaultConfigurationService;
import xyz.gortex.gmcplugins.core.localization.LocaleContext;
import xyz.gortex.gmcplugins.core.localization.LocalizedMessage;
import xyz.gortex.gmcplugins.core.localization.MessageArguments;
import xyz.gortex.gmcplugins.core.localization.MessageKey;
import xyz.gortex.gmcplugins.core.localization.internal.DefaultLocalizationService;
import xyz.gortex.gmcplugins.core.localization.internal.LocalePackId;
import xyz.gortex.gmcplugins.core.localization.internal.LocalePackRepository;
import xyz.gortex.gmcplugins.core.permission.PermissionDecision;
import xyz.gortex.gmcplugins.core.permission.PermissionProvider;
import xyz.gortex.gmcplugins.core.permission.PermissionProviderRegistration;
import xyz.gortex.gmcplugins.core.permission.PermissionProviderTier;
import xyz.gortex.gmcplugins.core.permission.PermissionRequest;
import xyz.gortex.gmcplugins.core.permission.internal.DefaultPermissionService;
import xyz.gortex.gmcplugins.core.platform.GCoreBootstrap;
import xyz.gortex.gmcplugins.core.platform.PlatformContext;
import xyz.gortex.gmcplugins.core.platform.PlatformIdentity;
import xyz.gortex.gmcplugins.core.platform.PlatformLogger;
import xyz.gortex.gmcplugins.core.runtime.module.GCoreModule;
import xyz.gortex.gmcplugins.core.runtime.module.ModuleContext;
import xyz.gortex.gmcplugins.core.runtime.module.ModuleDescriptor;
import xyz.gortex.gmcplugins.core.runtime.module.ModuleId;
import xyz.gortex.gmcplugins.core.runtime.module.ModuleVersion;
import xyz.gortex.gmcplugins.core.runtime.reload.ReloadCoordinator;
import xyz.gortex.gmcplugins.core.runtime.reload.RuntimeRevision;

final class PhaseTwoHarness implements AutoCloseable {
    private static final UUID ALLOWED_ID =
            UUID.fromString("00112233-4455-6677-8899-aabbccddeeff");
    private final ReloadCoordinator coordinator;
    private final Path configPath;
    private final MutableLocalePacks localePacks;
    private final DefaultConfigurationService configurations;
    private final DefaultLocalizationService localization;
    private final DefaultPermissionService permissions;
    private final DefaultCommandService commands;
    private final ConfigurationRegistration<Settings> settings;
    private final PermissionProviderRegistration permissionRegistration;
    private final CommandRegistration commandRegistration;
    private final GCoreBootstrap bootstrap;
    private boolean closed;

    private PhaseTwoHarness(Path root, String config, String messages) throws IOException {
        coordinator = new ReloadCoordinator(RuntimeRevision.empty());
        configPath = root.resolve("g-alchemist/settings.yml");
        Files.createDirectories(configPath.getParent());
        Files.write(configPath, config.getBytes(StandardCharsets.UTF_8));
        configurations = new DefaultConfigurationService(root, Runnable::run, coordinator);
        settings = configurations.register(ConfigurationDefinition.of(
                "g-alchemist", "settings", 1,
                Schemas.object(SettingsBuilder::new)
                        .required("strength", Schemas.integer(1, 10),
                                (builder, value) -> builder.strength = value)
                        .build(builder -> new Settings(builder.strength))));
        localePacks = new MutableLocalePacks(messages);
        localization = new DefaultLocalizationService(
                Runnable::run, coordinator, localePacks, value -> { });
        permissions = new DefaultPermissionService(problem -> { });
        permissionRegistration = permissions.register(new PermissionProvider() {
            @Override public String id() { return "test-platform"; }
            @Override public PermissionProviderTier tier() { return PermissionProviderTier.PLATFORM; }
            @Override public PermissionDecision check(PermissionRequest request) {
                return ALLOWED_ID.equals(request.subject().uniqueId().orElse(null))
                        ? PermissionDecision.allow(id())
                        : PermissionDecision.deny(id());
            }
        });
        SuggestionExecutor.TimeoutScheduler timeouts =
                (action, delayMillis) -> () -> { };
        commands = new DefaultCommandService(
                permissions, localization, Runnable::run, timeouts);
        commandRegistration = commands.register(command());
        bootstrap = new GCoreBootstrap(platformContext(), Collections.singletonList(
                runtimeModule(this::shutdownServices)));
        GCoreApi api = bootstrap.start();
        api.services().require(GCoreServiceKeys.CONFIGURATION);
        api.services().require(GCoreServiceKeys.LOCALIZATION);
        api.services().require(GCoreServiceKeys.PERMISSIONS);
        api.services().require(GCoreServiceKeys.COMMANDS);
        ReloadResult initial = reload().toCompletableFuture().join();
        if (!initial.applied()) throw new IllegalStateException("Initial Phase 2 reload failed");
    }

    static PhaseTwoHarness start(Path root, String config, String messages) throws IOException {
        return new PhaseTwoHarness(root, config, messages);
    }

    long revision() {
        return coordinator.current().number();
    }

    int strength() {
        return settings.snapshot().value().strength;
    }

    CompletableFuture<ReloadResult> reload() {
        return coordinator.reload().toCompletableFuture();
    }

    void replaceConfig(String yaml) throws IOException {
        Files.write(configPath, yaml.getBytes(StandardCharsets.UTF_8));
    }

    void replaceLocalePack(String yaml) {
        localePacks.replace(yaml);
    }

    CommandResult executeAsAllowedPlayer(String input) {
        return execute(input, CommandSubject.of(CommandSubjectType.PLAYER, "Alice", ALLOWED_ID));
    }

    CommandResult executeAsDeniedPlayer(String input) {
        return execute(input, CommandSubject.of(CommandSubjectType.PLAYER, "Mallory", UUID.randomUUID()));
    }

    String render(CommandResult result) {
        LocalizedMessage message = result.message().orElseThrow(
                () -> new IllegalStateException("Command result has no localized message"));
        return localization.renderPlain(message, locale());
    }

    void closeCommandRegistration() {
        commandRegistration.close();
    }

    boolean closed() {
        return closed;
    }

    private CommandResult execute(String input, CommandSubject subject) {
        List<String> tokens = Arrays.asList(input.split(" "));
        return commands.execute(CommandInvocation.of(
                subject, tokens.get(0), tokens.subList(1, tokens.size()), locale()))
                .toCompletableFuture().join();
    }

    private CommandDefinition command() {
        CommandHandler handler = (invocation, arguments) -> CompletableFuture.completedFuture(
                CommandResult.success(LocalizedMessage.of(
                        MessageKey.of("g-alchemist", "mix.available"),
                        MessageArguments.empty())));
        CommandNode strength = node("strength", StandardArgumentTypes.string(),
                Collections.<CommandNode>emptyList(), null, handler);
        CommandNode effect = node("effect", StandardArgumentTypes.string(),
                Collections.singletonList(strength), null, null);
        CommandNode mix = node("mix", null, Collections.singletonList(effect),
                "g-alchemist.use", null);
        CommandNode root = node("alchemy", null, Collections.singletonList(mix), null, null);
        return new CommandDefinition() {
            @Override public String namespace() { return "g-alchemist"; }
            @Override public String name() { return "alchemy"; }
            @Override public Set<String> aliases() { return Collections.emptySet(); }
            @Override public CommandNode root() { return root; }
        };
    }

    private static CommandNode node(String name, ArgumentType<?> type, List<CommandNode> children,
            String permission, CommandHandler handler) {
        return new CommandNode() {
            @Override public String name() { return name; }
            @Override public Optional<ArgumentType<?>> argumentType() { return Optional.ofNullable(type); }
            @Override public boolean optional() { return false; }
            @Override public List<CommandNode> children() { return children; }
            @Override public Optional<String> permission() { return Optional.ofNullable(permission); }
            @Override public Optional<CommandHandler> handler() { return Optional.ofNullable(handler); }
            @Override public Optional<SuggestionProvider> suggestionProvider() { return Optional.empty(); }
        };
    }

    private static LocaleContext locale() {
        return LocaleContext.of(null, null, new Locale("ru", "RU"), false);
    }

    @Override
    public void close() {
        if (closed) return;
        closed = true;
        bootstrap.close();
    }

    private void shutdownServices() {
        commandRegistration.close();
        permissionRegistration.close();
        settings.close();
        localization.close();
        configurations.close();
    }

    private GCoreModule runtimeModule(Runnable stopAction) {
        return new GCoreModule() {
            private ModuleContext context;
            @Override public ModuleDescriptor descriptor() {
                return ModuleDescriptor.of(ModuleId.of("phase-2-harness"),
                        ModuleVersion.parse("1.0.0"), Collections.emptyList());
            }
            @Override public void initialize(ModuleContext context) { this.context = context; }
            @Override public void start() {
                context.register(GCoreServiceKeys.CONFIGURATION, configurations);
                context.register(GCoreServiceKeys.LOCALIZATION, localization);
                context.register(GCoreServiceKeys.PERMISSIONS, permissions);
                context.register(GCoreServiceKeys.COMMANDS, commands);
            }
            @Override public void stop() { stopAction.run(); }
        };
    }

    private static PlatformContext platformContext() {
        PlatformLogger logger = new PlatformLogger() {
            @Override public void info(String message) { }
            @Override public void warn(String message, Throwable cause) { }
            @Override public void error(String message, Throwable cause) { }
        };
        return PlatformContext.of(PlatformIdentity.of("phase-2-test", "1.0"), logger,
                api -> () -> { });
    }

    private static final class SettingsBuilder { private int strength; }
    private static final class Settings {
        private final int strength;
        private Settings(int strength) { this.strength = strength; }
    }

    private static final class MutableLocalePacks implements LocalePackRepository {
        private final Map<LocalePackId, byte[]> packs =
                new LinkedHashMap<LocalePackId, byte[]>();
        private MutableLocalePacks(String yaml) { replace(yaml); }
        private void replace(String yaml) {
            packs.put(LocalePackId.of("g-alchemist", "ru_RU"),
                    yaml.getBytes(StandardCharsets.UTF_8));
        }
        @Override public Map<LocalePackId, byte[]> load() {
            return new LinkedHashMap<LocalePackId, byte[]>(packs);
        }
    }
}
