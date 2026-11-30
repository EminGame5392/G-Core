<!-- Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins -->
<!-- SPDX-License-Identifier: GPL-3.0-only -->

# G-Core на Paper/Purpur 1.16.5 (линия `legacy`)

Статус: **локальная сборка, не релиз**. `G-Core-<version>-legacy.jar` собирается из этой ветки и
проходит smoke-сценарий на тестовом Purpur `1.16.5-1171`
([аудит](../internal/audits/2026-11-07-legacy-platform-smoke.md)), но не опубликован и не
поддерживается как продукт.
Спецификация среза — [внутренний документ](../internal/specs/2026-11-07-g-core-legacy-paper-platform-design.md).

## Требования

- Paper или Purpur `1.16.5`. Spigot без Paper отклоняется при запуске: нужен Paper
  `AsyncTabCompleteEvent`.
- Java для сервера определяет сам сервер (Purpur `1.16.5-1171` работает на Java 16 и не
  стартует на 17). JAR G-Core собран в Java 8 bytecode.
- Сборка: `./gradlew :distributions:legacy:shadowJar`, результат —
  `distributions/legacy/build/libs/G-Core-<version>-legacy.jar`. Задача `check` дополнительно
  проверяет JAR (`verifyLegacyJar`).

## Подключение плагина-потребителя

```yaml
# plugin.yml потребителя
depend: [G-Core]
```

```kotlin
// build.gradle.kts потребителя
dependencies {
    compileOnly("xyz.gortex.gmcplugins:g-core-api:<version>") // артефакт ещё не опубликован
    compileOnly("com.destroystokyo.paper:paper-api:1.16.5-R0.1-SNAPSHOT")
}
```

```java
@Override
public void onEnable() {
    GCoreApi api = getServer().getServicesManager().load(GCoreApi.class);
    commands = api.services().require(GCoreServiceKeys.COMMANDS).register(definition);
    scheduler = api.services().require(GCoreServiceKeys.SCHEDULER).openScope("g-example");
    gui = api.services().require(GCoreServiceKeys.GUI).openScope("g-example");
}

@Override
public void onDisable() {
    commands.close();
    gui.close();
    scheduler.close();
}
```

Ядро нельзя встраивать в JAR потребителя. `g-core-api-text` на этой линии недоступен: Adventure
внутри G-Core перемещён в `xyz.gortex.gmcplugins.core.libs.kyori`, поэтому потребитель передаёт
`LocalizedMessage`, а рендеринг и отправку выполняет G-Core.

## Поведение на сервере

| Область | Поведение |
| --- | --- |
| Команды | Регистрируются в `CommandMap` с namespace владельца как префиксом: `/g-example:cmd` работает, даже если `/cmd` занят. Handler выполняется в главном потоке, результат отправляется там же. |
| Подсказки | Через Paper `AsyncTabCompleteEvent` вне главного потока, не дольше 200 ms. |
| Права | `Permissible.hasPermission` для онлайн-игрока и консоли; LuckPerms виден через свой `Permissible`. Офлайн-игрок и прочие субъекты — `UNDEFINED`, итог — запрет. |
| Scheduler | global/region/entity — главный поток, `Duration` округляется вверх до тиков; async — ограниченный пул G-Core, переполнение даёт `UNAVAILABLE`. Entity/region проверяются при планировании. |
| GUI | Собственный `InventoryHolder`; пока меню открыто, отменяются все клики и drag в верхнем и нижнем инвентаре; в runtime попадают только слоты меню. При остановке G-Core закрывает открытые меню. |
| Сообщения | Встроенный пакет `g-core/ru_RU`; переопределения и пакеты потребителя — `plugins/G-Core/locales/<namespace>/<ll_CC>.yml`, затем `ConfigurationService.reloadAll()`. Локаль сервера — `ru_RU`. |
| Конфигурации | `plugins/G-Core/configs/<namespace>/<name>.yml`. |
| События и сеть | `EventBus` и `MessagingService` доступны всегда. По умолчанию `configs/gcore/messaging.yml` задаёт `loopback`: сообщения ходят только внутри сервера. Для сети серверов нужен Redis, см. [события и сообщения](messaging.md). Онлайн-игроки для доставки игроку берутся из join/quit. |
| Перезагрузка | `reloadAll()` отклоняется с `RELOAD_ALREADY_RUNNING`, пока идёт другая перезагрузка, в том числе начальная загрузка G-Core сразу после включения. Потребитель повторяет попытку с паузой и ограниченным числом раз. |
| Консоль Windows | Java 16 пишет stdout в системной кодировке; для русского текста сервер запускают с `-Dfile.encoding=UTF-8 -Dsun.stdout.encoding=UTF-8`. |

Каталоги данных и фиксированная локаль сервера — решения среза и могут измениться до релиза.
Остальные ограничения — в [известных ограничениях](known-limitations.md).
