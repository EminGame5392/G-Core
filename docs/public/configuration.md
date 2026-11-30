<!-- Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins -->
<!-- SPDX-License-Identifier: GPL-3.0-only -->

# Конфигурация G-Core

Phase 2 предоставляет versioned typed YAML, migrations, validation и immutable
snapshots. Это готовый платформонезависимый runtime, но устанавливаемого
Minecraft server JAR и platform adapter пока нет.

## Типизированная регистрация

Схема задаётся явно и не использует reflection. Пример совместим с Java 8:

```java
import xyz.gortex.gmcplugins.core.GCoreApi;
import xyz.gortex.gmcplugins.core.GCoreServiceKeys;
import xyz.gortex.gmcplugins.core.config.ConfigurationDefinition;
import xyz.gortex.gmcplugins.core.config.ConfigurationRegistration;
import xyz.gortex.gmcplugins.core.config.ConfigurationSchema;
import xyz.gortex.gmcplugins.core.config.ConfigurationService;
import xyz.gortex.gmcplugins.core.config.Schemas;

public final class PluginSettings {
    private final int strength;

    private PluginSettings(int strength) {
        this.strength = strength;
    }

    public static ConfigurationRegistration<PluginSettings> register(GCoreApi core) {
        ConfigurationSchema<PluginSettings> schema = Schemas.object(Builder::new)
                .required("strength", Schemas.integer(1, 10), Builder::strength)
                .build(Builder::build);
        ConfigurationService service =
                core.services().require(GCoreServiceKeys.CONFIGURATION);
        return service.register(ConfigurationDefinition.of(
                "g-alchemist", "config", 1, schema));
    }

    private static final class Builder {
        private int strength;

        private void strength(Integer value) {
            strength = value.intValue();
        }

        private PluginSettings build() {
            return new PluginSettings(strength);
        }
    }
}
```

`ConfigurationRegistration.snapshot()` всегда возвращает immutable значение.
Обычный reload готовит все зарегистрированные конфигурации на injected executor
и публикует их одной общей revision. Ошибка parsing, migration или validation
оставляет весь прежний набор активным.

## Безопасная YAML-граница

Значения по умолчанию:

| Ограничение | Значение |
|---|---:|
| Размер файла | 4 MiB |
| Глубина | 64 |
| Алиасы | 50 |
| Узлы | 100 000 |
| Длина scalar | 1 MiB символов |

Duplicate keys, recursive aliases, custom/global tags, binary и несколько YAML
документов в одном файле отклоняются. Runtime создаёт только
scalar/sequence/mapping `ConfigNode`, поэтому YAML не может создать произвольный
Java-объект.

## Migrations, запись и секреты

Migration chain должна содержать каждый последовательный переход до актуальной
версии; downgrade запрещён. `writeMigrated()` — единственная операция записи:
она проверяет SHA-256 исходника, создаёт backup, выполняет fsync и пытается
сделать atomic replacement. Если `ATOMIC_MOVE` недоступен, исходник не
заменяется, а candidate сохраняется рядом.

Секрет занимает весь scalar: `${ENV:NAME}` читает environment, а
`${SECRET:key}` — упорядоченные secret sources. `SecretValue` не выводит
значение через `toString()`.

Основные коды ошибок: `CONFIG_PARSE`, `CONFIG_MIGRATION_CHAIN`,
`CONFIG_MIGRATION_FAILED`, `CONFIG_FIELD_MISSING`, `CONFIG_UNKNOWN_KEY`,
`CONFIG_SECRET_MISSING`, `CONFIG_SOURCE_CHANGED`,
`CONFIG_ATOMIC_MOVE_UNAVAILABLE` и `RELOAD_ALREADY_RUNNING`. Более точные
schema-коды доступны в `GCoreProblem.code()`.

## Статус интеграции

Runtime и fake-platform tests готовы. Путь к каталогу конфигурации и lifecycle
модуля будет предоставлять будущий Bukkit/Paper/Folia/Purpur/Velocity adapter.
До Phase 7 артефакт не опубликован и не является устанавливаемым плагином.
