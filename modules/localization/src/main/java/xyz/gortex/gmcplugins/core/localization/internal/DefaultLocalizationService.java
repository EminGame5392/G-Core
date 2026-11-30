// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.localization.internal;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import xyz.gortex.gmcplugins.core.config.ConfigNode;
import xyz.gortex.gmcplugins.core.config.ReloadResult;
import xyz.gortex.gmcplugins.core.config.internal.yaml.SafeYamlReader;
import xyz.gortex.gmcplugins.core.config.internal.yaml.YamlSecurityLimits;
import xyz.gortex.gmcplugins.core.localization.LocaleContext;
import xyz.gortex.gmcplugins.core.localization.LocalizationService;
import xyz.gortex.gmcplugins.core.localization.LocalizedMessage;
import xyz.gortex.gmcplugins.core.localization.MessageArgument;
import xyz.gortex.gmcplugins.core.localization.MessageArguments;
import xyz.gortex.gmcplugins.core.localization.MessageKey;
import xyz.gortex.gmcplugins.core.result.GCoreProblem;
import xyz.gortex.gmcplugins.core.result.GCoreResult;
import xyz.gortex.gmcplugins.core.runtime.reload.ReloadCandidate;
import xyz.gortex.gmcplugins.core.runtime.reload.ReloadCoordinator;
import xyz.gortex.gmcplugins.core.runtime.reload.ReloadParticipantRegistration;
import xyz.gortex.gmcplugins.core.runtime.reload.RevisionKey;
import xyz.gortex.gmcplugins.core.runtime.reload.RuntimeRevision;
import xyz.gortex.gmcplugins.core.text.ComponentMessageArgument;
import xyz.gortex.gmcplugins.core.text.TextBossBar;
import xyz.gortex.gmcplugins.core.text.TextLocalizationService;
import xyz.gortex.gmcplugins.core.text.TextTitle;

/** Revision-scoped localization service with safe typed MiniMessage arguments. */
public final class DefaultLocalizationService
        implements LocalizationService, TextLocalizationService, AutoCloseable {
    private static final RevisionKey<LocalizationRevision> REVISION_KEY =
            RevisionKey.of("localization", LocalizationRevision.class);
    private static final Component UNAVAILABLE = Component.text("Сообщение временно недоступно.");

    private final Executor executor;
    private final ReloadCoordinator coordinator;
    private final LocalePackRepository repository;
    private final SafeYamlReader yamlReader = new SafeYamlReader();
    private final LocalePackCompiler compiler = new LocalePackCompiler();
    private final LocaleFallbackChain fallbackChain = new LocaleFallbackChain();
    private final RevisionMessageCache messageCache;
    private final MiniMessage miniMessage = MiniMessage.builder().strict(true).build();
    private final ReloadParticipantRegistration participantRegistration;

    public DefaultLocalizationService(
            Executor executor,
            ReloadCoordinator coordinator,
            LocalePackRepository repository,
            Consumer<String> diagnostics) {
        this.executor = Objects.requireNonNull(executor, "executor");
        this.coordinator = Objects.requireNonNull(coordinator, "coordinator");
        this.repository = Objects.requireNonNull(repository, "repository");
        this.messageCache = new RevisionMessageCache(diagnostics);
        this.participantRegistration = coordinator.register("localization", this::prepare);
    }

    @Override
    public LocalizedMessage message(MessageKey key, MessageArguments arguments) {
        return LocalizedMessage.of(key, arguments);
    }

    @Override
    public String renderPlain(LocalizedMessage message, LocaleContext localeContext) {
        StringBuilder output = new StringBuilder();
        appendPlain(render(message, localeContext), output);
        return output.toString();
    }

    @Override
    public Component render(LocalizedMessage message, LocaleContext localeContext) {
        TemplateSelection selection = select(message, localeContext);
        return selection == null
                ? UNAVAILABLE
                : renderTemplate(selection.template, message.arguments());
    }

    @Override
    public List<Component> renderLines(
            LocalizedMessage message, LocaleContext localeContext) {
        TemplateSelection selection = select(message, localeContext);
        if (selection == null) {
            return Collections.singletonList(UNAVAILABLE);
        }
        String[] templates = selection.template.split("\\n", -1);
        List<Component> lines = new ArrayList<Component>(templates.length);
        for (String template : templates) {
            lines.add(renderTemplate(template, message.arguments()));
        }
        return Collections.unmodifiableList(lines);
    }

    @Override
    public TextTitle renderTitle(LocalizedMessage message, LocaleContext localeContext) {
        return TextTitle.of(
                render(message, localeContext),
                Component.empty(),
                Duration.ofMillis(500),
                Duration.ofSeconds(3),
                Duration.ofMillis(500));
    }

    @Override
    public TextBossBar renderBossBar(LocalizedMessage message, LocaleContext localeContext) {
        return TextBossBar.of(
                render(message, localeContext),
                1.0F,
                TextBossBar.Color.WHITE,
                TextBossBar.Overlay.PROGRESS);
    }

    ReloadResult reload() {
        return coordinator.reload().toCompletableFuture().join();
    }

    @Override
    public void close() {
        participantRegistration.close();
    }

    private CompletionStage<GCoreResult<ReloadCandidate>> prepare(RuntimeRevision current) {
        return CompletableFuture.supplyAsync(() -> compileRevision(current), executor);
    }

    private GCoreResult<ReloadCandidate> compileRevision(RuntimeRevision current) {
        Map<LocalePackId, byte[]> sources;
        try {
            sources = new java.util.TreeMap<LocalePackId, byte[]>(
                    Objects.requireNonNull(repository.load(), "locale packs"));
        } catch (RuntimeException error) {
            return failure("LOCALIZATION_SOURCE_FAILED");
        }
        Map<LocalePackId, LocalePackCompiler.LocalePack> packs =
                new LinkedHashMap<LocalePackId, LocalePackCompiler.LocalePack>();
        Set<String> namespaces = new LinkedHashSet<String>();
        Set<String> russianNamespaces = new LinkedHashSet<String>();
        for (Map.Entry<LocalePackId, byte[]> entry : sources.entrySet()) {
            LocalePackId id = Objects.requireNonNull(entry.getKey(), "locale pack id");
            byte[] bytes = Objects.requireNonNull(entry.getValue(), "locale pack bytes");
            GCoreResult<ConfigNode> parsed =
                    yamlReader.read(bytes, YamlSecurityLimits.defaults());
            if (!parsed.isSuccess()) {
                return failure("LOCALIZATION_PACK_INVALID");
            }
            GCoreResult<LocalePackCompiler.LocalePack> compiled =
                    compiler.compile(id, parsed.value().get());
            if (!compiled.isSuccess()) {
                return GCoreResult.failure(compiled.problem().get());
            }
            packs.put(id, compiled.value().get());
            namespaces.add(id.namespace());
            if ("ru_RU".equals(id.locale())) {
                russianNamespaces.add(id.namespace());
            }
        }
        if (!russianNamespaces.containsAll(namespaces)) {
            return failure("LOCALIZATION_RUSSIAN_PACK_REQUIRED");
        }
        LocalizationRevision revision = new LocalizationRevision(current.number() + 1L, packs);
        return GCoreResult.success(ReloadCandidate.of(REVISION_KEY, revision));
    }

    private TemplateSelection select(
            LocalizedMessage message, LocaleContext localeContext) {
        Objects.requireNonNull(message, "message");
        LocalizationRevision revision = coordinator.current().find(REVISION_KEY).orElse(null);
        if (revision == null) {
            return null;
        }
        MessageKey key = message.key();
        for (String locale : fallbackChain.resolve(localeContext)) {
            LocalePackCompiler.LocalePack pack =
                    revision.packs.get(LocalePackId.of(key.namespace(), locale));
            if (pack != null) {
                String template = pack.templates().get(key.value());
                if (template != null) {
                    return new TemplateSelection(template);
                }
            }
        }
        messageCache.missing(revision.number, key.toString());
        return null;
    }

    private Component renderTemplate(String template, MessageArguments arguments) {
        TagResolver.Builder resolvers = TagResolver.builder();
        for (Map.Entry<String, MessageArgument> entry : arguments.asMap().entrySet()) {
            resolvers.resolver(Placeholder.component(
                    entry.getKey(), component(entry.getValue())));
        }
        try {
            return miniMessage.deserialize(template, resolvers.build());
        } catch (RuntimeException error) {
            return UNAVAILABLE;
        }
    }

    private static Component component(MessageArgument argument) {
        if (argument instanceof ComponentMessageArgument) {
            return ((ComponentMessageArgument) argument).component();
        }
        if (argument.type() == MessageArgument.Type.EXTENSION) {
            return Component.text("[unsupported]");
        }
        return Component.text(String.valueOf(argument.value()));
    }

    private static void appendPlain(Component component, StringBuilder output) {
        if (component instanceof TextComponent) {
            output.append(((TextComponent) component).content());
        }
        for (Component child : component.children()) {
            appendPlain(child, output);
        }
    }

    private static GCoreResult<ReloadCandidate> failure(String code) {
        return GCoreResult.failure(GCoreProblem.of(
                code, "gcore.error.localization.reload"));
    }

    private static final class LocalizationRevision {
        private final long number;
        private final Map<LocalePackId, LocalePackCompiler.LocalePack> packs;

        private LocalizationRevision(
                long number, Map<LocalePackId, LocalePackCompiler.LocalePack> packs) {
            this.number = number;
            this.packs = Collections.unmodifiableMap(
                    new LinkedHashMap<LocalePackId, LocalePackCompiler.LocalePack>(packs));
        }
    }

    private static final class TemplateSelection {
        private final String template;

        private TemplateSelection(String template) {
            this.template = template;
        }
    }
}
