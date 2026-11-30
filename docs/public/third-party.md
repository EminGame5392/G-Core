<!-- gortex | https://g-world.fun -->

# Встроенные библиотеки G-Core для Paper/Purpur

Сборка перемещает классы зависимостей в собственное пространство имён
задачей Gradle Shadow. Тексты лицензий входят в JAR в `META-INF/licenses`.

| Компоненты | Лицензия | Исходники |
| --- | --- | --- |
| Adventure API, Key, MiniMessage, Serializer Commons, Gson и JSON 4.26.1 | MIT | [Adventure](https://github.com/PaperMC/adventure/tree/077d1d76a5858314bfc65bce23240739b3dcafc7) |
| Examination API и String 1.3.0 | MIT | [Examination](https://github.com/KyoriPowered/examination/tree/9a5ae17573ea7e8517a7af2cccd3e34029cc6421) |
| Option 1.1.0 | MIT | [Option](https://github.com/KyoriPowered/option/tree/c1f7a76af0882a4bf4466b0c1dc07af15261d775) |
| Gson 2.14.0 | Apache-2.0 | [Gson](https://github.com/google/gson/tree/3ff35d6269894901ab8006258395aafc4b9765cd) |
| SnakeYAML 2.7 | Apache-2.0 | [SnakeYAML](https://codeberg.org/snakeyaml/snakeyaml/src/commit/4a5fe6a077a65904460664c71406d97e7e0ebde6) |
| HikariCP 4.0.3 | Apache-2.0 | [HikariCP](https://github.com/brettwooldridge/HikariCP/tree/da838d36fa85fabcdd671a1fa4d9e22392e9e9a3) |
| MariaDB Connector/J 3.5.11 | LGPL-2.1-or-later | [MariaDB Connector/J](https://github.com/mariadb-corporation/mariadb-connector-j/tree/a4891f877f1c885a573194771c1ed0aacec0ce1d) |
| pgJDBC 42.7.14 и встроенные OnGres SCRAM/SASLprep/Stringprep | BSD-2-Clause и уведомления OnGres | [pgJDBC](https://github.com/pgjdbc/pgjdbc/tree/REL42.7.14) |
| Jedis 8.0.2 | MIT | [Jedis](https://github.com/redis/jedis/tree/eb8cd653e0400f30337e6cd927459d995cd8f5ba) |
| redis-authx-core 0.1.1-beta2 | MIT | [Исходники артефакта](https://repo.maven.apache.org/maven2/redis/clients/authentication/redis-authx-core/0.1.1-beta2/redis-authx-core-0.1.1-beta2-sources.jar) |
| Commons Pool 2.13.1 | Apache-2.0 | [Commons Pool](https://github.com/apache/commons-pool/tree/rel/commons-pool-2.13.1) |

Список закреплённых зависимостей и проверки упаковки находятся в Gradle.
Сборка G-Core для Velocity не включает перечисленные сторонние библиотеки.
