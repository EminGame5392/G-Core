<!-- Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins -->
<!-- SPDX-License-Identifier: GPL-3.0-only -->

# Участие в разработке G-Core

G-Core — open-source часть [GMCPlugins](https://gortex.xyz/gmcplugins) от
[gortex](https://gortex.xyz), лицензия `GPL-3.0-only`. Текущий этап —
**Phase 3 library runtime**. Серверные адаптеры и distributions ещё отсутствуют.

## Перед изменением

Прочитай [AGENTS.md](../../AGENTS.md), актуальную спецификацию и обе линии
документации. Новая dependency, Gradle plugin, публичный API, формат данных,
протокол, интеграция или архитектурное решение сначала согласуются с gortex.

Не подключай внешний код до проверки происхождения, лицензии и известных
рисков. Не добавляй приватные ключи, токены, пароли и реальные secrets.

## Разработка

Используется Gradle Kotlin DSL и цикл RED → GREEN → REFACTOR. Новый behavior
сначала получает failing test, затем минимальную реализацию и полный regression
run. Учебные комментарии, глобальные singleton и бесконтекстные классы
`Manager`, `Util`, `Helper` запрещены.

Каждый Java/Kotlin source обязан начинаться строками gortex и
`SPDX-License-Identifier: GPL-3.0-only`; это проверяется автоматически.

Основной локальный gate:

```bash
./gradlew clean check integrationTest
./gradlew --offline clean check integrationTest
./gradlew apiCompatibilityCheck
```

Coverage не может быть ниже 80% line ratio для testable production code. Для
критических областей действуют отдельные границы 90%, перечисленные в
[convention plugin](../../build-logic/src/main/kotlin/gmc.java-library-conventions.gradle.kts).
Они включают lifecycle/reload, YAML security, localization, permissions, scheduler и GUI.
Нельзя отключать failing tests,
ослаблять gates или переписывать API baseline без утверждённого изменения
контракта.

## Документация и коммиты

Изменение поведения одновременно обновляет внутреннее объяснение и публичную
русскую документацию. Описывай только реализованное состояние.

Перед коммитом проверь `git diff --check`, author headers, отсутствие secrets и
случайных generated files. Коммит подписывается `git commit -S`. Push,
публикация packages и создание release выполняются только по прямому разрешению
gortex.
