<!-- Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins -->
<!-- SPDX-License-Identifier: GPL-3.0-only -->

# Начало работы с G-Core API

Статус документа: **library runtime Phase 1–5 и срез `legacy` реализованы локально**.

Планируемая release-координата:
`xyz.gortex.gmcplugins:g-core-api:1.0.0`. Она **недоступна до Phase 7**: артефакт
ещё не опубликован ни в одном package repository. Пример ниже описывает будущую
compile-only интеграцию и сейчас служит проверяемым контрактом API.

## Gradle Kotlin DSL

```kotlin
dependencies {
    compileOnly("xyz.gortex.gmcplugins:g-core-api:1.0.0")
}
```

## Maven

```xml
<dependency>
  <groupId>xyz.gortex.gmcplugins</groupId>
  <artifactId>g-core-api</artifactId>
  <version>1.0.0</version>
  <scope>provided</scope>
</dependency>
```

Repository URL намеренно не указан. Каналы Maven Central, GitHub Packages и
GitHub Releases предусмотрены roadmap, но реализация публикации относится к Phase 7.
Доступных пакетов и проверенных endpoints для подключения пока нет.

## Получение и использование API

G-Core не предоставляет глобальный singleton. Platform adapter передаёт
`GCoreApi` плагину через bootstrap-интеграцию. Локальный срез `legacy` публикует его
в Bukkit `ServicesManager` ([руководство](../legacy-paper.md)). Адаптеров других платформ пока нет.

Полный compile-only пример потребителя:

```java
package example.plugin;

import java.util.Optional;
import xyz.gortex.gmcplugins.core.GCoreApi;
import xyz.gortex.gmcplugins.core.service.ServiceKey;

public final class ExampleIntegration {
    private static final ServiceKey<Runnable> SCHEDULER =
            ServiceKey.of("example", "scheduler", Runnable.class);

    private final GCoreApi core;

    public ExampleIntegration(GCoreApi core) {
        this.core = core;
    }

    public Optional<Runnable> scheduler() {
        return core.services().find(SCHEDULER);
    }
}
```

`ServiceKey` включает namespace, name и Java type. Оба текстовых сегмента
должны соответствовать `[a-z0-9][a-z0-9._-]{0,63}`. Используй `find` для
optional capability и `require` только когда отсутствие сервиса должно
немедленно остановить текущую операцию.

Consumer API реестра предоставляет только `find` и `require`. Регистрация сервисов
принадлежит runtime; сторонний плагин не может публиковать произвольный сервис через
этот интерфейс. Локальная шина событий и межсерверный transport ещё не реализованы.
Учебный ключ `example:scheduler` выше показывает поиск и сам по себе ничего не регистрирует.

Phase 2–3 закрепили стандартные ключи в `GCoreServiceKeys`: `CONFIGURATION`,
`LOCALIZATION`, `COMMANDS`, `PERMISSIONS`, `SCHEDULER` и `GUI`. Это только ключи
реестра, а не глобальный доступ к сервисам. Реализации будут доступны через
переданный `GCoreApi` после запуска соответствующих runtime-модулей:

```java
import xyz.gortex.gmcplugins.core.GCoreServiceKeys;
import xyz.gortex.gmcplugins.core.config.ConfigurationService;

ConfigurationService configurations =
        core.services().require(GCoreServiceKeys.CONFIGURATION);
```

Публичные result-модели используют `GCoreResult<T>` и `GCoreProblem` для
ожидаемых ошибок. Основной `g-core-api` остаётся независимым от Bukkit,
Adventure, SnakeYAML и LuckPerms. Adventure-типы вынесены в отдельный
`g-core-api-text`.

## Scheduler и GUI

Scheduler consumer открывает собственный scope и выбирает dispatcher по типу
владения. Закрытие scope отменяет его незавершённые задачи и запрещает новые:

```java
import xyz.gortex.gmcplugins.core.GCoreServiceKeys;
import xyz.gortex.gmcplugins.core.scheduler.SchedulerScope;
import xyz.gortex.gmcplugins.core.scheduler.SchedulerService;

SchedulerService scheduler =
        core.services().require(GCoreServiceKeys.SCHEDULER);
SchedulerScope tasks = scheduler.openScope("g-example");
tasks.async().execute(execution -> loadData());

// lifecycle плагина
tasks.close();
```

GUI также принадлежит scope. Каждая session имеет revision; direct update
применяется только при совпадении `expectedRevision`, а поздний результат action
не может перезаписать более новый screen. Любой backend-вызов маршрутизируется
через entity dispatcher игрока.

Подробные контракты, примеры и стабильные коды ошибок:

- [Scheduler и thread ownership](../scheduler.md);
- [GUI sessions и revisions](../gui.md).

Эти сервисы пока доступны только в library/fake-platform runtime. Без Phase 7
adapter scheduler не подключён к Bukkit/Paper/Folia, а GUI не открывает реальный
Minecraft inventory.

## Типизированная схема конфигурации

`ConfigNodes` создаёт безопасное immutable tree, а `Schemas` декодирует его без
reflection. Доступны строки, boolean, bounded integer/decimal, enum mapping,
duration, list, set, map, explicit object mapping и custom codec. Неизвестные
ключи обрабатываются политикой `REJECT`, `WARN` или `IGNORE`; default —
`REJECT`.

Runtime-модуль конфигурации читает UTF-8 YAML с ограничениями размера, depth,
aliases, nodes и scalar length. Duplicate keys, recursive aliases и
произвольные tags запрещены. Reload выполняет migrations и validation вне
игрового потока и публикует все snapshots одной общей revision.

`ConfigurationRegistration.writeMigrated()` — единственная явная операция
записи migrated tree. Обычный reload никогда не переписывает файл. Перед
записью проверяется, что оператор не изменил исходник после reload; затем
создаются backup, fsync и atomic replacement. При отсутствии `ATOMIC_MOVE`
исходник сохраняется, а candidate остаётся отдельным
`<name>.migrated-v<version>.yml`.

## Локализация и Adventure extension

Нейтральный `LocalizationService` создаёт `LocalizedMessage` и возвращает plain
text. Для Adventure output потребитель дополнительно подключает будущий
compile-only артефакт `g-core-api-text` и получает сервис по
`TextServiceKeys.LOCALIZATION`. Extension возвращает immutable `Component`,
список строк, `TextTitle` и `TextBossBar`; parser MiniMessage в публичный API не
входит.

Locale pack адресуется парой `namespace/locale`. Для каждого namespace
обязателен `ru_RU`. Поиск идёт через явную locale игрока, locale клиента, locale
сервера и `ru_RU`; при принудительном языке сервера первые два источника
игнорируются. Невалидный YAML или MiniMessage template отменяет весь reload и
оставляет предыдущую revision активной.

Обычные `MessageArgument` безопасно подставляются как текст и не могут добавить
click/hover event или MiniMessage tag. Доверенный Adventure component передаётся
только явно через `ComponentMessageArgument`:

```java
import net.kyori.adventure.text.Component;
import xyz.gortex.gmcplugins.core.text.ComponentMessageArgument;

ComponentMessageArgument action = ComponentMessageArgument.of(
        Component.text("RTP"));
```

До появления platform adapter эти сервисы нельзя получить на реальном
Minecraft-сервере, несмотря на готовность платформонезависимого runtime-модуля.

## Permissions

`PermissionService` выполняет синхронную проверку через упорядоченную цепочку
providers. Только `UNDEFINED` передаёт запрос дальше; `ALLOW` и `DENY` завершают
проверку. Ошибка provider всегда даёт fail-closed `DENY`, а если ни один provider
не принял решение, срабатывает `safe-default` отказ. Console не получает bypass.

Contexts перед вызовом provider обрезаются по краям, нормализуются в lower case
и ограничиваются 128 символами. Регистрация возвращает
`PermissionProviderRegistration`: после `close()` новые проверки больше не
видят provider, а уже начатая операция безопасно заканчивается на старом
immutable snapshot.

Optional LuckPerms adapter использует только уже загруженного пользователя и
cached permission data. Он не вызывает `loadUser`, не обращается к статическому
`LuckPermsProvider` и не изменяет permissions, группы или inheritance. До
реализации server bootstrap экземпляр `LuckPerms` и стандартный platform
provider подключить некому.

## Command tree и arguments

Runtime уже проверяет и копирует command tree до публикации. Некорректные
aliases, неоднозначные argument siblings, leaf без handler и неверные permission
nodes отклоняются при регистрации, а не во время команды. Закрытие registration
удаляет root и aliases из нового immutable snapshot.

Стандартный parser поддерживает string, greedy string, boolean, ограниченные
integer/long/decimal, enum, duration, UUID и namespaced identifier. Собственный
platform argument реализует обычный `ArgumentType<T>` и передаётся в node явно:
базовый модуль не сканирует classpath и не зависит от Bukkit или Velocity типов.

`CommandService` выполняет permission check до handler. Неожиданная ошибка
handler не раскрывает exception и возвращает `INTERNAL_ERROR` с correlation ID.
Suggestions ограничены 100 значениями и deadline 150 ms; результат старой tree
revision отбрасывается. Help строится из активного дерева, скрывает запрещённые
nodes и использует `LocalizationService`.

До server bootstrap этот runtime нельзя зарегистрировать в Bukkit или Velocity
command map, поэтому команды пока доступны только в библиотечных и fake-platform
тестах.

## Текущие ограничения

- API snapshot имеет Java 8 bytecode.
- Bukkit, Paper, Purpur, Folia и Velocity bootstrap ещё не реализованы.
- Runtime-реализации config, localization, permission, command, scheduler и GUI
  готовы, но не подключены к реальной Minecraft-платформе.
- Database и messaging services пока отсутствуют.
- Координата `1.0.0` не означает доступный пакет или готовый server plugin.
