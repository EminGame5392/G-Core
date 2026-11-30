<!-- Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins -->
<!-- SPDX-License-Identifier: GPL-3.0-only -->

# Хранилища и миграции

Статус: слой данных Phase 4 реализован локально и подключён к срезу `legacy`
(Paper/Purpur 1.16.5). Сценарии на SQLite проверены интеграционными тестами.
Матрица MySQL, MariaDB и PostgreSQL в Docker написана, но ещё не запускалась. Релиза `1.0.0` нет.

G-Core даёт плагину изолированное SQL-хранилище. Ваш код работает с обычным JDBC `Connection`.
G-Core отвечает за пул, очередь, транзакцию, таймаут и миграции схемы. ORM и построителя запросов нет.

## Открыть хранилище

```java
import xyz.gortex.gmcplugins.core.GCoreServiceKeys;
import xyz.gortex.gmcplugins.core.data.DatabaseDefinition;
import xyz.gortex.gmcplugins.core.data.DatabaseRegistration;
import xyz.gortex.gmcplugins.core.data.MigrationScript;

DatabaseDefinition definition = DatabaseDefinition.builder("galchemist")
        .migration(1, "mixes table", MigrationScript.common(
                "CREATE TABLE galchemist_mixes ("
                        + "player VARCHAR(36) NOT NULL PRIMARY KEY, potions INTEGER NOT NULL)"))
        .build();

core.services().require(GCoreServiceKeys.DATABASE).open(definition)
        .whenComplete((storage, failure) -> {
            // storage готов: все миграции применены
        });
```

Правила `DatabaseDefinition`:

- **Owner id.** Шаблон `[a-z][a-z0-9_]{0,31}`, обычно id плагина. Один владелец открывает
  хранилище один раз; повторный `open` до `close` даёт `DB_OWNER_OPEN`.
- **Миграции.** Версии идут строго 1, 2, 3… без пропусков. Описание не длиннее 200 символов.
- **SQL для разных движков.** `MigrationScript.perDialect(map)` задаёт свой SQL на каждый
  `SqlDialect`. `common(sql)` — один SQL для всех.
- **Разбиение скрипта.** Скрипт делится на операторы по `;`. Точки с запятой внутри строк,
  комментариев и PostgreSQL `$tag$`-блоков не считаются.

`open` не блокирует вызывающий поток. Его можно вызывать из `onEnable`.

## Транзакции

```java
storage.transaction(session -> {
    try (PreparedStatement update = session.connection().prepareStatement(
            "UPDATE " + session.table("mixes") + " SET potions = potions + 1 WHERE player = ?")) {
        update.setString(1, playerId.toString());
        return update.executeUpdate();
    }
}).whenComplete((changed, failure) ->
        scope.global().execute(execution -> showResult(changed, failure)));
```

Работа выполняется в потоке профиля, а не в игровом.
- Если `run` вернул значение, G-Core делает `commit`. Если выбросил исключение — `rollback`,
  и stage завершается этим исключением.
- Нельзя вызывать `close`, `commit`, `rollback()`, `setAutoCommit`, `setSchema` и подобные методы
  `Connection`. Соединение действительно только внутри `run`.
- К миру возвращайтесь через `SchedulerScope`, как в примере выше. Не вызывайте
  `join`/`get` на игровом потоке.

`DatabaseOptions.defaults().withTimeout(Duration.ofSeconds(3)).withReadOnly(true)` меняет таймаут
и включает режим чтения для одной транзакции.
- Таймаут считается с момента вызова и включает время ожидания в очереди.
- Операцию, у которой истёк таймаут или которую отменили, G-Core никогда не коммитит.
  Начатую работу он прерывает через `Connection.abort`, но мгновенной остановки драйвер не гарантирует.

`session.table("mixes")` возвращает `galchemist_mixes`. Логическое имя проверяется по шаблону
`[a-z][a-z0-9_]{0,40}`. Префикс — соглашение API, а не защита от другого плагина в той же JVM.

## Ошибки

Ошибки приходят как `DatabaseException`, его `code()` совпадает с константой класса:

| Код | Когда |
| --- | --- |
| `DB_QUEUE_FULL` | очередь профиля заполнена, операция отклонена сразу |
| `DB_TIMEOUT` | истёк таймаут операции |
| `DB_CIRCUIT_OPEN` | после пяти подряд ошибок соединения профиль временно отклоняет работу (backoff 1–60 с) |
| `DB_UNAVAILABLE` | нет соединения с базой |
| `DB_CLOSED` | хранилище или G-Core остановлены |
| `DB_SQL` | ошибка SQL; исходный `SQLException` — в `getCause()`, SQLState — в контексте |
| `DB_DRIVER_MISSING` | для движка профиля нет драйвера на этой платформе |
| `DB_PROFILE_UNKNOWN` | профиль не описан в `databases.yml` |
| `DB_CONFIG_INVALID` | секрет профиля не найден или имеет неверный формат |
| `DB_OWNER_OPEN` | владелец уже открыл хранилище |
| `DB_LOCK_TIMEOUT` | не дождались блокировки миграций |
| `DB_MIGRATION_CHECKSUM` | текст уже применённой миграции изменился |
| `DB_MIGRATION_FUTURE` | в базе есть версия новее, чем знает плагин (плагин откатили) |
| `DB_MIGRATION_DIRTY` | прошлая миграция на MySQL/MariaDB оборвалась на середине |
| `DB_MIGRATION_FAILED` | скрипт миграции завершился ошибкой |

Ошибка миграции проваливает `open` только этого плагина. G-Core, другие плагины и другие
профили продолжают работать. G-Core никогда не удаляет и не очищает таблицы плагинов.

## Миграции

- Миграции только вперёд, отката нет. Уже применённую миграцию нельзя редактировать:
  checksum (SHA-256 текста после замены CRLF на LF) остановит запуск. Изменения схемы
  оформляйте новой версией.
- Журнал всех владельцев хранится в таблице `gcore_schema_history` профиля.
- Несколько серверов на одной базе применяют миграцию ровно один раз. Это обеспечивает
  блокировка владельца: `BEGIN IMMEDIATE` на SQLite, `pg_try_advisory_lock` на PostgreSQL,
  `GET_LOCK` на MySQL/MariaDB.
- Атомарность зависит от движка:
  - на SQLite все недостающие миграции применяются одной транзакцией;
  - на PostgreSQL каждая миграция атомарна;
  - на MySQL/MariaDB DDL коммитится неявно. Если скрипт оборвался на середине,
    запись остаётся «грязной» (`DB_MIGRATION_DIRTY`). Исправьте схему вручную и удалите
    строку с `success = 0` из `gcore_schema_history`.

## Профили (оператор сервера)

Файл `plugins/G-Core/configs/gcore/databases.yml` создаётся при первом запуске:

```yaml
schema-version: 1
profiles:
  default:
    engine: sqlite
    file: data/gcore.db
  shared:
    engine: postgresql            # sqlite | mysql | mariadb | postgresql
    host: 127.0.0.1
    port: 5432
    database: gcore
    username: gcore
    password: ${SECRET:db-shared}
    schema: per-plugin            # только PostgreSQL: public | per-plugin
    pool: { max-size: 8, connection-timeout: 5s, max-lifetime: 30m }
    queue: { capacity: 256 }
    operation-timeout: 10s
    lock-timeout: 30s
    ssl: prefer                   # disable | prefer | require
owners:
  galchemist: shared
```

- **Профиль `default`** существует всегда: это SQLite-файл в каталоге G-Core.
- **`owners`** назначает плагину профиль. Без записи плагин получает запрошенный им профиль,
  обычно `default`.
- **Пароль** задаётся только ссылкой, текст пароля в файле запрещён:
  - `${SECRET:key}` читается из файла `plugins/G-Core/secrets/<key>`, не больше 4096 байт,
    перевод строки в конце игнорируется;
  - `${ENV:NAME}` читается из переменной окружения.
- **`schema: per-plugin`** (только PostgreSQL) создаёт для плагина schema `gcore_<owner>`.
- **`ssl`.** Для MariaDB `prefer` означает «TLS без проверки сертификата». Для защищённого
  канала используйте `require`.
- **Изменения профилей** применяются после перезапуска сервера. Открытые пулы не пересоздаются.

## Драйверы на Paper/Purpur 1.16.5

| Движок | Драйвер |
| --- | --- |
| SQLite | сервера: `sqlite-jdbc` 3.34.0 |
| MySQL | сервера: MySQL Connector/J 8.0.23 |
| MariaDB | встроен в G-Core: MariaDB Connector/J 3.5.11 |
| PostgreSQL | встроен в G-Core: pgJDBC 42.7.14 |

У серверных драйверов MySQL и SQLite есть известные уязвимости, см.
[аудит Phase 4](../internal/audits/2026-11-09-phase-4-dependencies.md). G-Core сам строит
JDBC URL и отключает загрузку локальных файлов, multi-query и получение публичного ключа
по сети, но обновить серверный драйвер не может.

Встроенные библиотеки перемещены в `xyz.gortex.gmcplugins.core.libs.*`. Их лицензии лежат
в `META-INF/licenses` JAR. Исходный код MariaDB Connector/J (LGPL-2.1-or-later):
<https://github.com/mariadb-corporation/mariadb-connector-j>, tag `3.5.11`.
