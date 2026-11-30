<!-- Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins -->
<!-- SPDX-License-Identifier: GPL-3.0-only -->

# Scheduler и thread ownership

Статус: платформонезависимый runtime Phase 3 реализован. Реальных adapters для
Bukkit, Spigot, Paper, Purpur и Folia пока нет, поэтому этот API ещё нельзя
использовать на рабочем Minecraft-сервере.

## Получение сервиса

`SchedulerService` выдаётся через переданный `GCoreApi`. У каждого плагина
должен быть собственный scope с валидным owner ID:

```java
import xyz.gortex.gmcplugins.core.GCoreServiceKeys;
import xyz.gortex.gmcplugins.core.scheduler.SchedulerScope;
import xyz.gortex.gmcplugins.core.scheduler.SchedulerService;

SchedulerService scheduler =
        core.services().require(GCoreServiceKeys.SCHEDULER);
SchedulerScope scope = scheduler.openScope("g-example");
```

Scope — граница lifecycle. При отключении плагина его нужно закрыть. После
`close()` новые задачи получают `REJECTED`, а незавершённые задачи этого scope
отменяются. Повторный `close()` безопасен.

## Выбор dispatcher

| Dispatcher | Назначение |
|---|---|
| `global()` | глобальная работа, которой не принадлежит region/entity state |
| `region(target)` | доступ к миру в точном region владельце |
| `entity(target)` | доступ к состоянию конкретной entity/player |
| `async()` | вычисления и неблокирующая работа без доступа к server state |

Пример typed targets:

```java
import java.time.Duration;
import java.util.UUID;
import xyz.gortex.gmcplugins.core.scheduler.EntityTarget;
import xyz.gortex.gmcplugins.core.scheduler.RegionTarget;
import xyz.gortex.gmcplugins.core.scheduler.TaskHandle;

UUID worldId = UUID.fromString("00112233-4455-6677-8899-aabbccddeeff");
UUID playerId = UUID.fromString("11223344-5566-7788-99aa-bbccddeeff00");

scope.region(RegionTarget.of(worldId, 128, -64))
        .execute(execution -> updateRegionState());
scope.entity(EntityTarget.of(playerId))
        .schedule(Duration.ofSeconds(1), execution -> updatePlayerState());

TaskHandle repeating = scope.global().repeat(
        Duration.ZERO,
        Duration.ofSeconds(30),
        execution -> refreshSharedSnapshot());
```

`RegionTarget` использует block X/Z: platform adapter сам переводит координаты
в формат своего scheduler. Runtime не хранит Bukkit `World`, `Location` или
`Entity` и не определяет server version в горячем пути.

## Состояние и отмена задачи

`TaskHandle` содержит immutable UUID и target, текущий `TaskStatus`, optional
`GCoreProblem` и операцию `cancel()`. Возможные состояния:

- `SCHEDULED` — принято backend и ожидает запуска;
- `RUNNING` — callback выполняется;
- `COMPLETED` — одноразовый callback успешно завершён;
- `CANCELLED` — отменено явно или закрытием scope;
- `FAILED` — callback завершился ошибкой;
- `REJECTED` — scope закрыт или target недоступен.

Успешный повторяющийся callback возвращается в `SCHEDULED`. Cancellation
терминальна: поздний backend reject или exception не может заменить её другим
status. Исключение consumer callback не выходит в platform scheduler.
Исключение повторяющегося callback переводит задачу в `FAILED`, публикует одну
диагностику и снимает регистрацию у platform scheduler, в том числе если ошибка
произошла до возврата platform handle. Backend отменяется не более одного раза.

## Стабильные ошибки

| Код | Значение |
|---|---|
| `SCHEDULER_SCOPE_CLOSED` | scope больше не принимает задачи |
| `SCHEDULER_TARGET_UNAVAILABLE` | adapter не может обслужить target |
| `SCHEDULER_TASK_FAILED` | callback завершился исключением |

`SCHEDULER_TASK_FAILED` получает opaque correlation ID для диагностики. Текст и
stack trace исключения не входят в публичный result.

## Важные ограничения

- `async()` не разрешает обращаться к миру, inventory или entity state.
- Поведение Folia считается поддержанным только после отдельного real-server
  adapter и smoke-test; наличие typed target само по себе не является
  заявлением поддержки.
- Persistent jobs, cron/calendar scheduler и сохранение задач после restart в
  Phase 3 отсутствуют.
- Координата `g-core-api:1.0.0` пока не опубликована; примеры описывают локально
  проверенный контракт будущего релиза.
