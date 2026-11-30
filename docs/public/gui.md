<!-- Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins -->
<!-- SPDX-License-Identifier: GPL-3.0-only -->

# GUI sessions и revisions

Статус: платформонезависимый runtime Phase 3 реализован. Реального inventory
adapter для Bukkit/Paper/Purpur/Folia пока нет, поэтому GUI не открывается на
Minecraft-сервере до Phase 7.

## Модель экрана

`GuiScreen` — immutable описание inventory: стабильный ID, размер от 9 до 54
слотов с шагом 9, локализованный title, mapping `slot -> GuiElement`, optional
drag handler и close handler.

`GuiElement` связывает `ItemModel` с optional click action. `ItemModel` содержит
только нейтральные данные:

- namespaced material, например `minecraft:stone`;
- положительный amount;
- optional локализованное display name;
- immutable lore;
- glint flag;
- optional non-negative custom model data.

Bukkit `ItemStack`, произвольные NBT/PDC и platform objects не принимаются и не
кэшируются runtime.

```java
import java.util.Collections;
import xyz.gortex.gmcplugins.core.gui.GuiElement;
import xyz.gortex.gmcplugins.core.gui.GuiScreen;
import xyz.gortex.gmcplugins.core.gui.GuiUpdate;
import xyz.gortex.gmcplugins.core.gui.ItemModel;

ItemModel icon = ItemModel.of(
        "minecraft:compass",
        1,
        title,
        Collections.emptyList(),
        true,
        null);
GuiElement element = GuiElement.of(
        icon,
        interaction -> loadNextScreen(interaction)
                .thenApply(GuiUpdate::replace));
GuiScreen screen = GuiScreen.of(
        "main",
        27,
        title,
        Collections.singletonMap(Integer.valueOf(13), element),
        null,
        event -> releaseSessionData(event.sessionId()));
```

Action возвращает `CompletionStage<GuiUpdate>`: `noChange()`,
`replace(screen)` или `close()`. Runtime не блокирует entity thread ожиданием
результата.

## Scope и открытие session

```java
import java.util.UUID;
import java.util.concurrent.CompletionStage;
import xyz.gortex.gmcplugins.core.GCoreServiceKeys;
import xyz.gortex.gmcplugins.core.gui.GuiResult;
import xyz.gortex.gmcplugins.core.gui.GuiScope;
import xyz.gortex.gmcplugins.core.gui.GuiService;
import xyz.gortex.gmcplugins.core.gui.GuiSubject;

GuiService gui = core.services().require(GCoreServiceKeys.GUI);
GuiScope scope = gui.openScope("g-example");
GuiSubject player = GuiSubject.of(
        UUID.fromString("11223344-5566-7788-99aa-bbccddeeff00"),
        "Player");
CompletionStage<GuiResult> opening = scope.open(player, screen);
```

Scope владеет всеми своими sessions и закрывает их с причиной `SCOPE_CLOSED`.
Для UUID игрока активна не более чем одна G-Core session. Новое успешное
открытие закрывает предыдущую с причиной `REPLACED`.

Open/render/close всегда проходят через entity dispatcher этого player UUID.
Platform backend обязан отменить native click/drag до передачи события runtime,
поэтому shift-click, double-click, number-key swap и drop не обходят handlers.

## Revision-checked update

Session начинает с revision `0`. Прямое обновление принимает ожидаемую revision:

```java
long expected = session.revision();
CompletionStage<GuiResult> update = session.update(expected, replacement);
```

При совпадении backend сначала применяет новый immutable view, затем runtime
увеличивает revision ровно на единицу. Несовпадение возвращает `STALE` с кодом
`GUI_STALE_REVISION` и не вызывает backend.

Click/drag action захватывает текущие session ID и revision. Consumer action
работает на injected bounded executor. После completion короткое применение
возвращается через entity dispatcher и повторно проверяет session/revision.
Если другой update уже победил, поздний результат без побочных изменений
отбрасывается.

## Закрытие

`GuiSession.close()` и `GuiScope.close()` идемпотентны. Close handler получает
immutable `GuiCloseEvent` с session ID, последней revision, subject и причиной:

- `PLAYER` — inventory закрыл игрок;
- `REPLACED` — открыта новая G-Core session;
- `SCOPE_CLOSED` — завершён lifecycle владельца;
- `PLUGIN` — session закрыта через API/action;
- `BACKEND` — platform boundary завершила session.

Handler вызывается не более одного раза. Повторный platform close не может
переоткрыть или повторно завершить session.

При остановке G-Core GUI-модуль останавливается раньше scheduler. Работа,
оставшаяся в entity queue, не теряется: каждая принятая операция либо выполняется
своей задачей, либо завершается ровно один раз. Session закрывается логически с
однократным close handler. Ожидающий `open` получает `REJECTED`/`GUI_SCOPE_CLOSED`,
`update` — `GUI_SESSION_CLOSED`, `close()` — `CLOSED`. Живых sessions не остаётся.
Runtime не вызывает platform close вне entity thread. Закрытие ещё открытого
native inventory при отключении остаётся обязанностью будущего platform adapter.

## Стабильные ошибки

| Код | Значение |
|---|---|
| `GUI_SCOPE_CLOSED` | scope больше не принимает sessions |
| `GUI_BACKEND_FAILED` | platform adapter отклонил операцию |
| `GUI_STALE_REVISION` | update относится к старой revision |
| `GUI_ACTION_FAILED` | action вернул null или завершился ошибкой |
| `GUI_SESSION_CLOSED` | операция относится к закрытой session |

Unexpected action/backend exception не раскрывается игроку. Диагностика
`GUI_ACTION_FAILED` и отказ dispatch получают opaque correlation ID.

## Важные ограничения

- Pagination — логика плагина поверх immutable screens, готового paginator API
  в Phase 3 нет.
- Anvil, sign и chat input, database-backed state и per-tick animations не
  реализованы.
- Неизвестный material или неподдерживаемое item field будущий adapter может
  безопасно отклонить как backend failure.
- Координата `g-core-api:1.0.0` пока не опубликована, а server JAR отсутствует.
