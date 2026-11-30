<!-- Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins -->
<!-- SPDX-License-Identifier: GPL-3.0-only -->

# События и межсерверные сообщения

Статус: Phase 5 реализован локально и подключён к срезу `legacy` (Paper/Purpur 1.16.5).
- Два runtime над общим брокером проверены интеграционным тестом.
- Клиент Jedis проверен против RESP-сервера на loopback.
- Тест на настоящем Redis 7 в Docker написан, но ещё не запускался.
- Релиза `1.0.0` нет.

G-Core даёт два механизма:

- **`EventBus`** — типизированные события внутри одного сервера, между плагинами;
- **`MessagingService`** — типизированные сообщения между серверами одной сети через Redis.

Оба вызывают обработчики не в потоке отправителя. Оба ограничивают очереди и сообщают
о переполнении. Задать контракт событий (например, для ивентов G-World) — дело плагинов-потребителей.

## Локальные события

```java
import xyz.gortex.gmcplugins.core.GCoreServiceKeys;
import xyz.gortex.gmcplugins.core.event.EventBus;
import xyz.gortex.gmcplugins.core.event.EventDispatch;
import xyz.gortex.gmcplugins.core.event.EventScope;
import xyz.gortex.gmcplugins.core.event.EventType;

static final EventType<MixBrewed> MIX_BREWED = EventType.of("galchemist", "mix-brewed", MixBrewed.class);

EventBus bus = core.services().require(GCoreServiceKeys.EVENTS);
EventScope events = bus.openScope("galchemist");
events.subscribe(MIX_BREWED, EventDispatch.GLOBAL, mix -> {
    // главный поток сервера: можно трогать мир
});
bus.publish(MIX_BREWED, new MixBrewed(player, potion));

// onDisable
events.close();
```

- **Диспетчер.** `GLOBAL` — главный поток (через scheduler G-Core). `ASYNC` — общий
  ограниченный пул. Обработчик никогда не выполняется внутри `publish`.
- **Ответ `publish`.** `EventDelivery`: сколько подписчиков приняли событие (`accepted`)
  и у скольких очередь была полна (`dropped`). Приоритетов и отмены события нет.
- **Порядок.** Каждый подписчик получает события в порядке публикации. Очередь подписчика —
  256 событий. При переполнении событие отбрасывается, а в журнал раз в минуту пишется `EVENT_QUEUE_FULL`.
- **Ошибки.** Исключение обработчика не мешает другим подписчикам. В журнал пишется
  `EVENT_HANDLER_FAILED` с correlation ID, без содержимого события.
- **Owner id.** Шаблон `[a-z0-9][a-z0-9._-]{0,63}`. После `close()` подписки scope неактивны.

## Сообщения между серверами

Сообщение описывается типом с версией и codec в JSON:

```java
import xyz.gortex.gmcplugins.core.messaging.MessageCodec;
import xyz.gortex.gmcplugins.core.messaging.MessageType;

static final MessageCodec<RaidStarted> RAID_CODEC = new MessageCodec<RaidStarted>() {
    @Override public String encode(RaidStarted raid) { return gson.toJson(raid); }
    @Override public RaidStarted decode(String json) throws MessageFormatException {
        RaidStarted raid = gson.fromJson(json, RaidStarted.class);
        if (raid == null || raid.arena == null) throw new MessageFormatException("arena");
        return raid;
    }
};
static final MessageType<RaidStarted> RAID = MessageType.of("gevents", "raid-started", 1, RAID_CODEC);
```

- `encode` должен вернуть JSON-**объект**. G-Core проверяет размер и глубину до отправки.
- `decode` получает только кадры, прошедшие подпись и все проверки. Остальное — ваша
  валидация полей. Исключение `decode` отклоняет сообщение; обработчик не вызывается.
- Несовместимое изменение формата — новая версия (`@2`). Серверы со старой версией её не примут.

Отправка, подписка и запросы:

```java
MessagingScope network = core.services().require(GCoreServiceKeys.MESSAGING).openScope("gevents");

network.listen(RAID, EventDispatch.GLOBAL, (context, raid) -> {
    // context.sourceServerId(), context.sentAtMillis(), context.target()
});
network.send(MessageTarget.broadcast(), RAID, new RaidStarted("north"))
        .whenComplete((ignored, failure) -> { /* failure — MessagingException */ });

network.respond(ARENA_QUERY, ARENA_STATE, EventDispatch.ASYNC,
        (context, query) -> loadStateAsync(query)); // CompletionStage<ArenaState>

network.request("arena-1", ARENA_QUERY, query, ARENA_STATE, Duration.ofSeconds(3))
        .whenComplete((state, failure) -> { });
```

Адресаты (`MessageTarget`):
- **`broadcast()`** — все серверы сети, включая этот.
- **`server(id)`** — один сервер.
- **`player(uuid)`** — сервер, на котором игрок сейчас.
  - Доставка не гарантирует «ровно один раз»: при переходе игрока между серверами сообщение
    может потеряться или прийти дважды.
  - `request` игроку не поддерживается.

Сообщение самому себе доставляется сразу, без Redis.

### Гарантии

- **At-most-once.** Redis Pub/Sub не хранит сообщения. Пропущенное во время разрыва связи
  не повторяется. Надёжность обеспечивает потребитель: таймаут, повтор, идемпотентность.
- **Явный результат.** У каждой операции он свой. Ожиданий без срока нет:
  таймаут запроса по умолчанию 5 с, максимум 60 с.
- **Ответчик.** Один на тип запроса на сервере. Повторный `respond` даёт `IllegalStateException`.
- **Закрытие scope.** Его ожидающие запросы завершаются `MSG_CLOSED`.

| Код `MessagingException` | Когда |
| --- | --- |
| `MSG_UNAVAILABLE` | Нет связи с Redis, режим `loopback` при запросе к другому серверу, сервис ещё не настроен |
| `MSG_TIMEOUT` | Ответ не пришёл вовремя |
| `MSG_QUEUE_FULL` | Переполнена очередь отправки или лимит ожидающих запросов |
| `MSG_TOO_LARGE` | Кадр больше `limits.max-frame-kib` |
| `MSG_FORMAT` | Codec вернул не объект, превышена глубина JSON, ответ не разобран |
| `MSG_NO_RESPONDER` | На сервере-получателе нет ответчика этого типа |
| `MSG_REJECTED` | Очередь ответчика на получателе полна |
| `MSG_REMOTE_FAILED` | Ответчик бросил исключение или вернул ошибку |
| `MSG_CLOSED` | Scope или сервис закрыт |

## Настройка сети (оператор сервера)

Файл `plugins/G-Core/configs/gcore/messaging.yml` создаётся при первом запуске.
По умолчанию `transport: loopback`: сервер работает сам по себе, статус `LOCAL_ONLY`.
Изменения применяются после перезапуска сервера.

```yaml
schema-version: 1
server-id: lobby-1          # уникален в сети: [a-z0-9][a-z0-9-]{0,31}
network: gworld             # одинаков на всех серверах сети
transport: redis
secret: ${SECRET:network}   # ≥ 32 байт, одинаков на всех серверах
previous-secret: ''         # старый ключ на время ротации
redis:
  host: 10.0.0.5
  port: 6379
  username: gcore
  password: ${SECRET:redis}
  database: 0
  tls: false
limits:
  max-frame-kib: 64         # до 1024
  max-depth: 16             # до 64
  clock-window: 30s         # 5s–120s
  request-timeout: 5s       # до 60s
queues:
  outbound: 1024            # до 10000
  subscription: 256
  pending-requests: 1024
```

- **Секреты.** Задаются только ссылками. `${SECRET:network}` читается из файла
  `plugins/G-Core/secrets/network`, `${ENV:NAME}` — из переменной окружения.
  - Сетевой секрет отличается от пароля Redis.
  - Он подписывает кадры HMAC-SHA256. Кадры с чужой подписью отбрасываются.
  - Все серверы, знающие секрет, доверяют друг другу.
- **Ротация.**
  1. На всех серверах укажите новый `secret`, а старый перенесите в `previous-secret`.
  2. Перезапустите серверы по одному.
  3. Когда все обновлены, очистите `previous-secret`.
- **Часы.** Кадр старше `clock-window` отклоняется. Синхронизируйте время серверов (NTP).
- **Права в Redis.** Достаточно ACL-пользователя с правами только на свои каналы:

  ```text
  user gcore on >ПАРОЛЬ resetchannels &gcore:* -@all +ping +select +publish +subscribe +unsubscribe +client|setname +client|setinfo
  ```

- **TLS.** `tls: true` проверяет сертификат по trust store JVM и имя хоста. Самоподписанный
  сертификат нужно добавить в trust store Java.
- **Ошибки настройки.** Сервис остаётся `DOWN`, в журнале появляется `MSG_CONFIG_INVALID`
  с причиной: нет секрета, секрет короче 32 байт, нет пароля Redis.

Каналы Redis: `gcore:<network>:all` и `gcore:<network>:server:<server-id>`.

## Диагностика

Журнал не содержит payload, секретов и UUID игроков. Повторяющиеся записи — не чаще раза в минуту со счётчиком.

| Код | Смысл |
| --- | --- |
| `MSG_FRAME_REJECTED` | Входящий кадр отброшен; `reason`: `size`, `signature`, `format`, `network`, `clock`, `replay`, `replay-full`, `target`, `rate`, `type`, `codec` |
| `MSG_TRANSPORT_STATUS` | Связь с Redis потеряна (`down`) или работает наполовину (`degraded`); переподключение каждые 1–30 с |
| `MSG_HANDLER_FAILED` | Обработчик или ответчик бросил исключение (с correlation ID) |
| `MSG_SUBSCRIPTION_QUEUE_FULL`, `MSG_INBOUND_FULL` | Получатель не успевает; сообщения отброшены |
| `MSG_CONFIG_INVALID` | Сервис не включён из-за настроек |

Широковещательное сообщение типа, на который этот сервер не подписан, — нормальный трафик.
Оно не попадает в журнал.

## Лимиты

| Лимит | По умолчанию |
| --- | --- |
| Кадр | 64 KiB |
| Глубина JSON | 16 |
| Входящих от одного сервера | 200/с, всплеск 400 |
| Повторы `id` | хранятся двойное окно времени, до 100 000; при заполнении новые кадры отклоняются |
| Очередь отправки | 1024 кадра |
| Очередь подписчика | 256 |
| Ожидающих запросов | 1024 на сервер-адресат |
