<!-- Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins -->
<!-- SPDX-License-Identifier: GPL-3.0-only -->

# G-Core

`G-Core` — обязательное общее основание бесплатных плагинов
[GMCPlugins](https://gortex.xyz/gmcplugins) от
[gortex](https://gortex.xyz). Репозиторий распространяется по лицензии
`GPL-3.0-only`.

Текущий статус: **Phase 5 (шина событий и межсерверная связь) реализован локально**. В Java 8 API
зафиксированы стабильные контракты конфигурации, локализации, команд,
permissions, scheduler, GUI, SQL-хранилищ, локальной шины событий и сообщений между серверами. Есть локальный адаптер Paper/Purpur 1.16.5 и legacy JAR; адаптеры других платформ и релиз ещё не готовы. Модули
конфигурации и локализации
работают через общую transactional revision:
конфигурация загружает bounded safe YAML, выполняет migrations и публикует
immutable snapshots, локализация заранее компилирует locale packs и безопасно
рендерит MiniMessage через отдельное Adventure extension API, а permission chain
атомарно публикует providers и закрывается при любом сбое активного источника.
Command runtime валидирует immutable tree, разбирает typed arguments, проверяет
permissions до handler и ограничивает asynchronous suggestions по revision,
deadline и числу результатов. Scheduler runtime маршрутизирует global, region,
entity и async задачи через platform-neutral SPI, связывает их со scope и
переводит handles в терминальные состояния при cancellation или ошибке. GUI runtime хранит immutable
screens, применяет изменения только по ожидаемой revision, отменяет нативные
click/drag операции на границе адаптера и отбрасывает устаревшие async results.
В Paper/Purpur принятая одноразовая асинхронная задача ждёт места в
ограниченной очереди. Нагрузка не превращает её в молча потерянный вызов.
Слой данных даёт плагину изолированное хранилище на SQLite, MySQL, MariaDB или
PostgreSQL с ограниченной очередью, таймаутами, circuit breaker и forward-only
миграциями с SHA-256. Шина событий доставляет типизированные события подписчикам
сервера в async-пуле или главном потоке. Сервис сообщений обменивается подписанными
HMAC-SHA256 кадрами между серверами через Redis Pub/Sub:
- broadcast, адресная доставка серверу и игроку;
- request/response с таймаутом;
- защита от повтора, лимиты размера, глубины и частоты.

Без Redis сервис работает в пределах одного сервера. Матрицы Testcontainers для БД и Redis
написаны, но ещё не запускались.

Три сценария статического разбора — права предков в suggestions, очистка падающего
repeating task и GUI shutdown — воспроизведены регрессионными тестами и исправлены.
Оставшиеся ограничения перечислены в [известных ограничениях](docs/public/known-limitations.md).

> Есть локальный срез `legacy`: адаптер Paper/Purpur 1.16.5 и
> `G-Core-<version>-legacy.jar`, проверенные smoke-сценарием на тестовом Purpur `1.16.5-1171`
> ([руководство](docs/public/legacy-paper.md)).
> Локальные сборки остаются предварительными. Поддержка Spigot и Folia запланирована.

## Общедоступная сборка для Velocity

Для Velocity `4.3.1-45` используется Java 26. Gradle проверяет SHA-256
локальной копии Velocity. В команде укажите её абсолютный путь.

```sh
./gradlew check :platforms:velocity:jar "-PvelocityJar=/path/to/velocity-4.3.1-45.jar"
```

Файл `platforms/velocity/build/libs/G-Core-<version>-velocity.jar` устанавливается
в каталог `plugins` прокси. Он запускает базовое ядро, публикует экземпляр
`GCoreApi` в адаптере и снимает публикацию при остановке. Сервисы модулей
Paper/Purpur в эту сборку не входят. G-Access объявляет зависимость от
`g-core` в дескрипторе Velocity.

## Структура

| Модуль | Назначение |
|---|---|
| `g-core-api` | Стабильные контракты API, result-модели и ключи пользовательских сервисов |
| `g-core-runtime` | Реестр сервисов, module graph, lifecycle и runtime facade |
| `g-core-platform-spi` | Минимальная граница запуска и публикации API платформой |
| `g-core-api-text` | Стабильное Adventure extension API без MiniMessage parser в контракте |
| `g-core-scheduler-spi` | Нейтральная граница будущих platform scheduler adapters |
| `g-core-gui-spi` | Нейтральная inventory boundary и нормализованные события |
| `modules/config` | Безопасная загрузка, migrations и revision snapshots конфигурации |
| `modules/localization` | Locale fallback, компиляция MiniMessage и Adventure rendering |
| `modules/permissions` | Fail-closed permission chain и immutable provider snapshots |
| `modules/commands` | Immutable command tree, validation и typed argument parser |
| `modules/scheduler` | Scope ownership, task state и lifecycle scheduler service |
| `modules/gui` | Player sessions, revisions, actions и GUI lifecycle |
| `g-core-data-spi` | Граница платформы: какие JDBC-драйверы доступны |
| `modules/data` | Профили БД, пулы HikariCP, очереди, circuit breaker и миграции |
| `g-core-messaging-spi` | Граница транспорта сообщений и списка игроков сервера |
| `modules/events` | Локальная шина событий: scopes владельцев, ограниченные очереди |
| `modules/messaging` | Кадры GCM1, HMAC, replay cache, лимиты, request/response, loopback |
| `modules/messaging-redis` | Транспорт Redis Pub/Sub на Jedis 8.0.2 |
| `integrations/luckperms` | Optional provider только для уже загруженных данных LuckPerms |
| `platforms/paper` | Адаптер Paper/Purpur 1.16.5: bootstrap, scheduler, GUI, мост команд, права, locale |
| `distributions/legacy` | Устанавливаемый `G-Core-<version>-legacy.jar` с перемещёнными библиотеками |
| `platforms/velocity` | Общедоступный `G-Core-<version>-velocity.jar` с базовым runtime |
| `integration-tests/phase-3` | Общая проверка bootstrap, ownership и stale-result protection |
| `integration-tests/phase-4` | SQLite vertical slice: миграция ровно один раз, checksum, очередь, остановка |
| `integration-tests/phase-4-containers` | MySQL 8.4, MariaDB 11.4, PostgreSQL 16 в Docker, задача `containerTest` |
| `integration-tests/phase-5` | Два runtime над общим брокером: события, запросы, чужой ключ, таймаут |
| `integration-tests/phase-5-containers` | Redis 7 с ACL-пользователем в Docker, задача `containerTest` |
| `integration-tests/legacy-smoke` | Плагин-потребитель только для тестового стенда, не публикуется |

Базовое направление зависимостей сохраняется:
`g-core-api ← g-core-runtime ← g-core-platform-spi`. Scheduler и GUI имеют
отдельные SPI, а runtime-модули зависят от них только на adapter boundary.
Minecraft-типы в стабильный API не добавляются.

## Локальная сборка

Нужны JDK 17 для Gradle 9.8.2 и локальный JDK 8 для запуска Java 8 тестов.
Автоматическая загрузка toolchain отключена.

Quality gates дополнительно используют POSIX `sh`, `find`, `sed`, `sort` и `diff`.
Наличие `gradlew.bat` не устраняет эти зависимости. Исторический аудит выполнен на
macOS. На Windows online и offline gates проходят с `sh` из Git for Windows в `PATH`
и JDK 8 (не JRE), см. [известные ограничения](docs/public/known-limitations.md). Условия безопасного запуска
внешнего кода описаны в [инструкции для разработчиков](docs/public/contributing.md).

```bash
./gradlew clean check integrationTest
./gradlew --offline clean check integrationTest
./gradlew apiCompatibilityCheck
# Требует Docker, в check не входит:
./gradlew :integration-tests:phase-4-containers:containerTest
./gradlew :integration-tests:phase-5-containers:containerTest
```

`check` запускает тесты, JaCoCo, проверку исходных заголовков, TestKit fixtures и
сравнение публичного API с Java 8 baseline. `verifyRelease` намеренно завершается
ошибкой, пока в Phase 7 не появятся проверенные дистрибутивы.

## Документация

- [Начало работы с API](docs/public/api/getting-started.md)
- [Конфигурация](docs/public/configuration.md)
- [Локализация](docs/public/localization.md)
- [Команды и permissions](docs/public/commands-and-permissions.md)
- [Scheduler и thread ownership](docs/public/scheduler.md)
- [GUI sessions и revisions](docs/public/gui.md)
- [Хранилища и миграции](docs/public/data.md)
- [События и межсерверные сообщения](docs/public/messaging.md)
- [Совместимость](docs/public/compatibility.md)
- [Paper/Purpur 1.16.5 (legacy)](docs/public/legacy-paper.md)
- [Участие в разработке](docs/public/contributing.md)
- [Известные ограничения](docs/public/known-limitations.md)

Координата `xyz.gortex.gmcplugins:g-core-api:1.0.0` зарезервирована планом, но
артефакт ещё нигде не опубликован. Детали приведены в руководстве по API.

## Автор и лицензия

Автор: [gortex](https://gortex.xyz). Проект:
[GMCPlugins](https://gortex.xyz/gmcplugins). Исходный код доступен по
[GPL-3.0-only](LICENSE).
Для Purpur/Paper legacy доступна [консоль управления плагинами](docs/public/plugin-management.md).

[Руководство проекта](docs/wiki/Home.md).
