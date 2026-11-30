<!-- Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins -->
<!-- SPDX-License-Identifier: GPL-3.0-only -->

# Команды и permissions G-Core

Phase 2 реализует платформонезависимые command tree, typed parser, help,
suggestions и fail-closed permission chain. Bukkit/Velocity command map и
standard platform permission provider пока отсутствуют, поэтому
устанавливаемого server JAR нет.

## Проверка permission

Console не получает неявный bypass. Пример совместим с Java 8:

```java
import java.util.UUID;
import xyz.gortex.gmcplugins.core.GCoreApi;
import xyz.gortex.gmcplugins.core.GCoreServiceKeys;
import xyz.gortex.gmcplugins.core.permission.PermissionContexts;
import xyz.gortex.gmcplugins.core.permission.PermissionRequest;
import xyz.gortex.gmcplugins.core.permission.PermissionService;
import xyz.gortex.gmcplugins.core.permission.PermissionSubject;
import xyz.gortex.gmcplugins.core.permission.PermissionSubjectType;

public final class AccessCheck {
    public static boolean mayUse(GCoreApi core, UUID playerId, String name) {
        PermissionService permissions =
                core.services().require(GCoreServiceKeys.PERMISSIONS);
        PermissionSubject player = PermissionSubject.of(
                PermissionSubjectType.PLAYER, name, playerId);
        return permissions.isAllowed(PermissionRequest.of(
                player, "g-example.use", PermissionContexts.empty()));
    }
}
```

Providers читаются из immutable snapshot. Порядок tier: authoritative,
LuckPerms, граница будущего Vault adapter, standard platform и safe-default.
Только `UNDEFINED` продолжает поиск; `ALLOW` и `DENY` завершают его. Exception,
`null` или чужой provider ID дают немедленный `DENY` и degraded health.
Contexts нормализуются, а каждое значение ограничено 128 символами.

LuckPerms capability получает API constructor injection и читает только уже
загруженного пользователя и cached permission data. Он не вызывает `loadUser`,
не использует статический `LuckPermsProvider`, не меняет permissions и не
обращается к БД.

## Command tree и выполнение

До регистрации дерево глубоко копируется и проверяется. Duplicate labels,
неоднозначные argument siblings, циклы, leaf без handler и неверные permission
nodes отклоняются сразу. Встроены string, greedy string, boolean, bounded
integer/long/decimal, enum, duration, UUID и namespaced identifier. Platform
argument подключается как явный `ArgumentType<T>`, без classpath scanning.

Execution сначала разбирает input и проверяет permissions всех посещённых
nodes, затем запускает handler на injected executor. Неожиданная ошибка не
раскрывается пользователю: результат содержит `INTERNAL_ERROR` и opaque
correlation ID.

Suggestions ограничены 100 значениями и deadline 150 ms. Просроченный результат
или результат старой tree revision отбрасывается. Как и исполнение, подсказки
проверяют права корня и каждого пройденного узла: при запрете на любом предке
ответ пуст, а provider подсказок не вызывается. Help строится из того же
дерева, скрывает запрещённые nodes и локализуется через `LocalizationService`.

Основные коды выполнения: `COMMAND_UNAVAILABLE`, `COMMAND_INVALID_USAGE`,
`COMMAND_PERMISSION_DENIED` и `INTERNAL_ERROR`. Сбой permission provider
возвращает `PERMISSION_PROVIDER_FAILURE` и всегда остаётся fail-closed.

## Статус интеграции

Library runtime проверен unit и fake-plugin vertical-slice тестами. Регистрация
в Bukkit/Paper/Folia/Purpur или Velocity, преобразование sender и platform
permissions относятся к будущим adapters и пока не заявляются как доступные.
