<!-- Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins -->
<!-- SPDX-License-Identifier: GPL-3.0-only -->

# Совместимость G-Core

Текущий статус: **Phase 3 library runtime и локальный срез `legacy`**, не серверный релиз.

## Java

- Публичный API и foundation runtime: Java 8 bytecode (major version 52).
- Сборка: Gradle 9.8.2 на JDK 17.
- Тестирование Java 8 контракта: локальный JDK 8 toolchain.
- Автоматическая загрузка JDK отключена.

`javap -public -s` baseline проверяет public descriptors в `g-core-api`.
Protected-члены этим режимом не проверяются. Для `g-core-api-text` существует
отдельный baseline. Это текущая проверка поверхности исходного API, не полный
release gate бинарной совместимости с опубликованными версиями.

## Minecraft-платформы

Единственная собранная линия — локальный срез `legacy`:
**проверено на Purpur `1.16.5-1171`** (JDK 16, за Velocity `4.3.1-45`) одним smoke-сценарием,
см. [руководство](legacy-paper.md). Это не заявление о поддержке Paper/Purpur 1.16.5 в целом и
не релиз. Spigot без Paper отклоняется при запуске. Поддержка Spigot, Bukkit, Folia, Velocity
и остальных линий не заявляется; они будут подтверждаться server smoke-tests конкретных
patch-версий в Phase 7.

## Стабильность пакетов

Стабильными кандидатами являются API service contracts из `g-core-api` и отдельный
Adventure extension API `g-core-api-text` со своим baseline. Базовый API не получает
зависимость от Adventure через это расширение. Packages `core.runtime` и
`core.platform` относятся к внутренней foundation реализации и могут меняться
до публичного `1.0.0`.

Стабильный API включает контракты scheduler и GUI, но packages
`core.scheduler.spi`, `core.gui.spi` и `core.*.internal` являются adapter/runtime
границами. Они не предназначены для обычных G-* plugins и могут изменяться до
первого server release.

Планируемая координата `xyz.gortex.gmcplugins:g-core-api:1.0.0` пока недоступна.
Наличие исходного baseline не означает публикацию пакета или server JAR.

## Лицензия и проект

G-Core входит в [GMCPlugins](https://gortex.xyz/gmcplugins), создан
[gortex](https://gortex.xyz) и распространяется по `GPL-3.0-only`.
