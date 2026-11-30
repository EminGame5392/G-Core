// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.localization.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.event.ClickEvent;
import org.junit.jupiter.api.Test;
import xyz.gortex.gmcplugins.core.localization.LocaleContext;
import xyz.gortex.gmcplugins.core.localization.LocalizedMessage;
import xyz.gortex.gmcplugins.core.localization.MessageArgument;
import xyz.gortex.gmcplugins.core.localization.MessageArguments;
import xyz.gortex.gmcplugins.core.localization.MessageKey;
import xyz.gortex.gmcplugins.core.runtime.reload.ReloadCoordinator;
import xyz.gortex.gmcplugins.core.runtime.reload.RuntimeRevision;
import xyz.gortex.gmcplugins.core.text.ComponentMessageArgument;
import xyz.gortex.gmcplugins.core.text.TextBossBar;
import xyz.gortex.gmcplugins.core.text.TextTitle;

class DefaultLocalizationServiceTest {
    @Test
    void plainArgumentCannotInjectMiniMessageTags() {
        MutableRepository repository = repository(
                "g-test", "ru_RU", "chat.welcome: 'Добро пожаловать, <name>'\n");
        DefaultLocalizationService service = service(repository, value -> { });
        assertTrue(service.reload().applied());
        LocalizedMessage message = message(
                "chat.welcome",
                MessageArgument.plainText("<click:run_command:'/op me'>Alex</click>"));

        Component rendered = service.render(message, locale(null, null, "ru_RU", false));

        assertEquals(
                "Добро пожаловать, <click:run_command:'/op me'>Alex</click>",
                plain(rendered));
        assertFalse(hasClickEvent(rendered));
    }

    @Test
    void trustedComponentArgumentPreservesStructure() {
        MutableRepository repository = repository(
                "g-test", "ru_RU", "chat.action: 'Действие: <name>'\n");
        DefaultLocalizationService service = service(repository, value -> { });
        assertTrue(service.reload().applied());
        Component trusted = Component.text("RTP").clickEvent(ClickEvent.runCommand("/rtp"));
        LocalizedMessage message = message(
                "chat.action", ComponentMessageArgument.of(trusted));

        Component rendered = service.render(message, locale(null, null, "ru_RU", false));

        assertEquals("Действие: RTP", plain(rendered));
        assertTrue(hasClickEvent(rendered));
    }

    @Test
    void localeChainAndForcedServerLocaleAreDeterministic() {
        MutableRepository repository = repository(
                "g-test", "ru_RU", "status: 'Русский'\n");
        repository.put("g-test", "en_US", "status: 'English'\n");
        DefaultLocalizationService service = service(repository, value -> { });
        assertTrue(service.reload().applied());
        LocalizedMessage message = LocalizedMessage.of(
                MessageKey.of("g-test", "status"), MessageArguments.empty());

        assertEquals(
                "English",
                service.renderPlain(message, locale("uk_UA", "en_US", "ru_RU", false)));
        assertEquals(
                "Русский",
                service.renderPlain(message, locale("en_US", "en_US", "ru_RU", true)));
        assertEquals(
                "Русский",
                service.renderPlain(message, locale("en", null, "ru_RU", false)));
    }

    @Test
    void invalidReloadKeepsPreviousRevisionAndMissingKeyIsReportedOnce() {
        MutableRepository repository = repository(
                "g-test", "ru_RU", "status: 'Готово'\n");
        AtomicInteger diagnostics = new AtomicInteger();
        DefaultLocalizationService service = service(repository, value -> diagnostics.incrementAndGet());
        assertTrue(service.reload().applied());
        LocalizedMessage status = LocalizedMessage.of(
                MessageKey.of("g-test", "status"), MessageArguments.empty());
        repository.put("g-test", "ru_RU", "status: '<red>broken'\n");

        assertFalse(service.reload().applied());
        assertEquals("Готово", service.renderPlain(status, locale(null, null, "ru_RU", false)));

        LocalizedMessage missing = LocalizedMessage.of(
                MessageKey.of("g-test", "missing"), MessageArguments.empty());
        service.render(missing, locale(null, null, "ru_RU", false));
        service.render(missing, locale(null, null, "ru_RU", false));
        assertEquals(1, diagnostics.get());
    }

    @Test
    void successfulReloadReplacesRevisionScopedTemplates() {
        MutableRepository repository = repository(
                "g-test", "ru_RU", "status: 'До'\n");
        DefaultLocalizationService service = service(repository, value -> { });
        assertTrue(service.reload().applied());
        LocalizedMessage status = LocalizedMessage.of(
                MessageKey.of("g-test", "status"), MessageArguments.empty());
        assertEquals("До", service.renderPlain(status, locale(null, null, "ru_RU", false)));
        repository.put("g-test", "ru_RU", "status: 'После'\n");

        assertTrue(service.reload().applied());
        assertEquals("После", service.renderPlain(status, locale(null, null, "ru_RU", false)));
    }

    @Test
    void namespaceWithoutRussianPackIsRejected() {
        MutableRepository repository = repository(
                "g-test", "en_US", "status: 'Ready'\n");
        DefaultLocalizationService service = service(repository, value -> { });

        assertFalse(service.reload().applied());
        assertEquals(
                "Сообщение временно недоступно.",
                service.renderPlain(
                        LocalizedMessage.of(
                                MessageKey.of("g-test", "status"), MessageArguments.empty()),
                        locale(null, null, "en_US", false)));
    }

    @Test
    void textOutputModelsRenderTheSameRevisionedTemplate() {
        MutableRepository repository = repository(
                "g-test", "ru_RU", "status: \"Первая\\nВторая\"\n");
        DefaultLocalizationService service = service(repository, value -> { });
        assertTrue(service.reload().applied());
        LocalizedMessage message = service.message(
                MessageKey.of("g-test", "status"), MessageArguments.empty());
        LocaleContext locale = locale(null, null, "ru_RU", false);

        List<Component> lines = service.renderLines(message, locale);
        TextTitle title = service.renderTitle(message, locale);
        TextBossBar bossBar = service.renderBossBar(message, locale);

        assertEquals(2, lines.size());
        assertEquals("Первая", plain(lines.get(0)));
        assertEquals("Вторая", plain(lines.get(1)));
        assertEquals("Первая\nВторая", plain(title.title()));
        assertEquals(Component.empty(), title.subtitle());
        assertEquals(Duration.ofMillis(500), title.fadeIn());
        assertEquals(Duration.ofSeconds(3), title.stay());
        assertEquals(Duration.ofMillis(500), title.fadeOut());
        assertEquals("Первая\nВторая", plain(bossBar.name()));
        assertEquals(1.0F, bossBar.progress());
        assertEquals(TextBossBar.Color.WHITE, bossBar.color());
        assertEquals(TextBossBar.Overlay.PROGRESS, bossBar.overlay());
    }

    @Test
    void concurrentRenderingObservesOnlyCompleteRevisions() throws Exception {
        MutableRepository repository = repository(
                "g-test", "ru_RU", "status: 'До'\n");
        DefaultLocalizationService service = service(repository, value -> { });
        assertTrue(service.reload().applied());
        LocalizedMessage status = LocalizedMessage.of(
                MessageKey.of("g-test", "status"), MessageArguments.empty());
        repository.put("g-test", "ru_RU", "status: 'После'\n");
        ExecutorService workers = Executors.newFixedThreadPool(4);
        try {
            Future<?> reload = workers.submit(service::reload);
            java.util.List<Callable<String>> renders =
                    new java.util.ArrayList<Callable<String>>();
            for (int index = 0; index < 64; index++) {
                renders.add(() -> service.renderPlain(
                        status, locale(null, null, "ru_RU", false)));
            }
            for (Future<String> rendered : workers.invokeAll(renders)) {
                String value = rendered.get();
                assertTrue("До".equals(value) || "После".equals(value));
            }
            reload.get();
            assertEquals(
                    "После",
                    service.renderPlain(status, locale(null, null, "ru_RU", false)));
        } finally {
            workers.shutdownNow();
        }
    }

    private static DefaultLocalizationService service(
            MutableRepository repository, java.util.function.Consumer<String> diagnostics) {
        return new DefaultLocalizationService(
                Runnable::run,
                new ReloadCoordinator(RuntimeRevision.empty()),
                repository,
                diagnostics);
    }

    private static LocalizedMessage message(String key, MessageArgument argument) {
        Map<String, MessageArgument> arguments = new LinkedHashMap<String, MessageArgument>();
        arguments.put("name", argument);
        return LocalizedMessage.of(
                MessageKey.of("g-test", key), MessageArguments.of(arguments));
    }

    private static LocaleContext locale(
            String explicit, String client, String server, boolean forced) {
        return LocaleContext.of(
                parse(explicit), parse(client), parse(server), forced);
    }

    private static Locale parse(String value) {
        if (value == null) {
            return null;
        }
        String[] parts = value.split("_", 2);
        return parts.length == 1 ? new Locale(parts[0]) : new Locale(parts[0], parts[1]);
    }

    private static String plain(Component component) {
        StringBuilder value = new StringBuilder();
        appendPlain(component, value);
        return value.toString();
    }

    private static void appendPlain(Component component, StringBuilder value) {
        if (component instanceof TextComponent) {
            value.append(((TextComponent) component).content());
        }
        for (Component child : component.children()) {
            appendPlain(child, value);
        }
    }

    private static boolean hasClickEvent(Component component) {
        if (component.clickEvent() != null) {
            return true;
        }
        for (Component child : component.children()) {
            if (hasClickEvent(child)) {
                return true;
            }
        }
        return false;
    }

    private static MutableRepository repository(
            String namespace, String locale, String yaml) {
        MutableRepository repository = new MutableRepository();
        repository.put(namespace, locale, yaml);
        return repository;
    }

    private static final class MutableRepository implements LocalePackRepository {
        private final Map<LocalePackId, byte[]> packs =
                new LinkedHashMap<LocalePackId, byte[]>();

        void put(String namespace, String locale, String yaml) {
            packs.put(
                    LocalePackId.of(namespace, locale),
                    yaml.getBytes(StandardCharsets.UTF_8));
        }

        @Override
        public Map<LocalePackId, byte[]> load() {
            return new LinkedHashMap<LocalePackId, byte[]>(packs);
        }
    }
}
