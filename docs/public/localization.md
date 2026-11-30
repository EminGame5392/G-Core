<!-- Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins -->
<!-- SPDX-License-Identifier: GPL-3.0-only -->

# Локализация G-Core

Локализация Phase 2 загружает bounded YAML packs, проверяет strict MiniMessage
во время reload и публикует их общей immutable revision. Для каждого namespace
обязателен `ru_RU`. Готового server JAR и Adventure `Audience` adapter пока нет.

## Locale pack

```yaml
chat.welcome: '<green>Добро пожаловать, <name></green>'
```

Ключ задаётся парой namespace/value. Нейтральный Java 8 API умеет вернуть plain
text без Adventure-типа:

```java
import java.util.Collections;
import java.util.Locale;
import xyz.gortex.gmcplugins.core.GCoreApi;
import xyz.gortex.gmcplugins.core.GCoreServiceKeys;
import xyz.gortex.gmcplugins.core.localization.LocaleContext;
import xyz.gortex.gmcplugins.core.localization.LocalizationService;
import xyz.gortex.gmcplugins.core.localization.LocalizedMessage;
import xyz.gortex.gmcplugins.core.localization.MessageArgument;
import xyz.gortex.gmcplugins.core.localization.MessageArguments;
import xyz.gortex.gmcplugins.core.localization.MessageKey;

public final class WelcomeMessage {
    public static String render(GCoreApi core) {
        LocalizationService service =
                core.services().require(GCoreServiceKeys.LOCALIZATION);
        LocalizedMessage message = service.message(
                MessageKey.of("g-example", "chat.welcome"),
                MessageArguments.of(Collections.singletonMap(
                        "name", MessageArgument.plainText("Alex"))));
        LocaleContext locale = LocaleContext.of(
                null, Locale.forLanguageTag("ru-RU"), Locale.forLanguageTag("ru-RU"), false);
        return service.renderPlain(message, locale);
    }
}
```

Fallback идёт в порядке explicit locale → client locale → server locale →
`ru_RU`. При forced server locale первые два источника пропускаются.

## Безопасные аргументы и Adventure

Обычный `MessageArgument` превращается в текстовый `Component`: переданная
строка не может внедрить MiniMessage tag, click или hover event. Доверенный
Adventure component разрешён только через явный `ComponentMessageArgument` из
отдельного `g-core-api-text`. Этот extension возвращает immutable `Component`,
`TextTitle` и `TextBossBar`, но не публикует MiniMessage parser или live
`Audience`.

Невалидный YAML, template или отсутствие обязательного русского pack отменяют
весь reload. Основные коды: `LOCALIZATION_PACK_INVALID`,
`LOCALIZATION_RUSSIAN_PACK_REQUIRED` и `LOCALIZATION_SOURCE_FAILED`.
Отсутствующий message key возвращает безопасный текст «Сообщение временно
недоступно.» и диагностируется не чаще одного раза на revision.

## Статус интеграции

Library runtime и Adventure extension реализованы. Доставка chat/title/boss bar
конкретному игроку появится в platform adapters; до этого сервис проверяется в
unit и fake-plugin integration tests и не устанавливается на сервер отдельно.
