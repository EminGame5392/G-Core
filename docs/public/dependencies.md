<!-- Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins -->
<!-- SPDX-License-Identifier: GPL-3.0-only -->

# Внешние зависимости G-Core

G-Core остаётся проектом под лицензией GPL-3.0-only. Каждая внешняя библиотека
фиксируется по версии, проверяется до подключения и получает только необходимый
scope.

## Foundation-сборка

На первом этапе используются три build/test-компонента. Они не входят в
серверный runtime и не должны упаковываться в готовые плагины.

| Компонент | Версия | Для чего используется | Лицензия | Официальный источник |
|---|---:|---|---|---|
| Gradle | 9.8.2 | воспроизводимая multi-module сборка с Kotlin DSL | Apache-2.0 | [gradle/gradle](https://github.com/gradle/gradle/tree/v9.8.2) |
| JUnit Jupiter | 5.14.4 | unit и integration tests на Java 8+ | EPL-2.0 | [junit-team/junit-framework](https://github.com/junit-team/junit-framework/tree/r5.14.4) |
| JaCoCo | 0.8.16 | отчёты и пороги покрытия тестами | EPL-2.0 | [jacoco/jacoco](https://github.com/jacoco/jacoco/tree/v0.8.16) |

JUnit 5 выбран вместо JUnit 6, потому что foundation API должен оставаться
совместимым с Java 8. Gradle запускается на современной JDK, а Java 8 bytecode
собирается отдельным toolchain.

## Библиотеки Phase 2

Следующие версии утверждены для реализации базовых пользовательских сервисов,
но до завершения Phase 2 не означают наличие готового server JAR:

| Компонент | Версия | Для чего используется | Лицензия | Официальный источник |
|---|---:|---|---|---|
| SnakeYAML | 2.7 | безопасное чтение YAML через ограниченный Node API | Apache-2.0 | [snakeyaml/snakeyaml](https://codeberg.org/snakeyaml/snakeyaml/src/tag/snakeyaml-2.7) |
| Adventure API | 4.26.1 | отдельный `g-core-api-text` с `Component` | MIT | [PaperMC/adventure](https://github.com/PaperMC/adventure/tree/v4.26.1) |
| Adventure MiniMessage | 4.26.1 | компиляция и rendering locale templates | MIT | [PaperMC/adventure](https://github.com/PaperMC/adventure/tree/v4.26.1/text-minimessage) |
| LuckPerms API | 5.5 | optional permission provider, только `compileOnly` | MIT | [LuckPerms/LuckPerms](https://github.com/LuckPerms/LuckPerms/tree/v5.5/api) |

Adventure API разрешает небольшой транзитивный graph: `adventure-key 4.26.1`,
`examination-api 1.3.0`, `examination-string 1.3.0` и
`annotations 26.0.2-1`. Они распространяются под MIT или Apache-2.0 и не
добавляют network, filesystem или native runtime.

G-Core не использует произвольную YAML-десериализацию, Java object tags и
compact constructors. MiniMessage получает пользовательские значения только
через безопасные типизированные resolvers. LuckPerms API не шейдится и не
загружает пользователей или данные из БД во время permission check.

## Phase 3

Scheduler и GUI runtime не добавляют внешних библиотек. Их стабильные contracts,
adapter SPI, atomic state machines и deterministic fake backends реализованы на
Java standard library и внутренних модулях G-Core. Реальные Paper/Folia/Bukkit
API не подключены и будут отдельно проверяться вместе с platform adapters в
Phase 7.

## Срез legacy (Paper/Purpur 1.16.5)

| Компонент | Версия | Для чего используется | Scope |
|---|---:|---|---|
| Paper API | `1.16.5-R0.1-20211218.082619-371` | компиляция адаптера, репозиторий PaperMC | `compileOnly`, в JAR не входит |
| Gradle Shadow plugin | 9.6.1 | сборка `G-Core-<version>-legacy.jar` с relocation | только сборка |
| Gson | 2.14.0 | JSON-мост текста в BungeeCord Chat API сервера | встраивается с relocation |
| adventure-text-serializer-gson | 4.26.1 | сериализация Adventure → JSON 1.16.5 | встраивается с relocation |

Adventure, MiniMessage, SnakeYAML и Gson в legacy JAR перемещены в
`xyz.gortex.gmcplugins.core.libs.*`, потому что Paper 1.16.5 содержит свои старые версии.
Стендовый потребитель `integration-tests/legacy-smoke` компилируется против полного Paper API,
включая его Adventure 4.7.0, Gson 2.8.0 и SnakeYAML 1.27, и не публикуется. Подробности и
advisories — во [внутреннем аудите](../internal/audits/2026-11-07-legacy-platform-dependencies.md).

## Phase 4: данные

| Компонент | Версия | Для чего используется | Scope |
|---|---:|---|---|
| HikariCP | 4.0.3 | пул соединений сетевых движков | `modules/data`, в legacy JAR с relocation |
| pgJDBC | 42.7.14 | драйвер PostgreSQL | в legacy JAR с relocation |
| MariaDB Connector/J | 3.5.11 | драйвер MariaDB (LGPL-2.1-or-later) | в legacy JAR с relocation |
| sqlite-jdbc | 3.34.0 | тесты; на сервере используется серверный | только тесты |
| MySQL Connector/J | 8.0.23 | `containerTest`; на сервере используется серверный | только тесты |
| Testcontainers | 2.0.5 | MySQL/MariaDB/PostgreSQL в Docker | только `containerTest` |

SLF4J в JAR не встраивается: его предоставляет сервер. Лицензии встроенных драйверов и пула
лежат в `META-INF/licenses`. Подробности и advisories — во
[внутреннем аудите](../internal/audits/2026-11-09-phase-4-dependencies.md).

## Phase 5: события и сообщения

| Компонент | Версия | Для чего используется | Scope |
|---|---:|---|---|
| Jedis | 8.0.2 | клиент Redis для транспорта Pub/Sub (MIT) | `modules/messaging-redis`, в legacy JAR с relocation |
| redis-authx-core | 0.1.1-beta2 | типы, без которых не создаётся `JedisPubSub` (MIT) | транзитивно, в legacy JAR с relocation |
| Apache Commons Pool 2 | 2.13.1 | транзитивная зависимость Jedis (Apache-2.0) | в legacy JAR с relocation |
| org.json | 20260719 | только команды RedisJSON/Search Jedis | исключён из JAR, проверено тестом |
| Testcontainers | 2.0.5 | Redis 7 в Docker | только `containerTest` |

Подробности — во [внутреннем аудите](../internal/audits/2026-11-09-phase-5-dependencies.md).

## Меры безопасности

- Все версии фиксируются без dynamic selectors.
- Gradle distribution и wrapper проверяются по официальным SHA-256.
- Maven dependencies получают strict verification metadata и lockfiles.
- Для Phase 2 проверены точные source tags, Maven Central JAR/POM/sources,
  лицензии, Java 8 bytecode и известные advisories.
- JaCoCo запускается только в test JVM с file-output; TCP/JMX modes запрещены.
- JUnit и JaCoCo не попадают в production JAR.
- Внешние библиотеки не шейдятся в публичные API-артефакты; Adventure API
  остаётся явной зависимостью только `g-core-api-text`.
- Новая версия или новый внешний компонент проходят отдельную проверку и
  утверждение.

Полный внутренний аудит включает происхождение релизов, advisories,
транзитивный graph и остаточные риски. Публикация server distributions на этом
этапе ещё не выполняется.
