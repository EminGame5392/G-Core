// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

import com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar
import java.util.zip.ZipFile

plugins {
    id("gmc.java8-library-conventions")
    alias(libs.plugins.shadow)
}

base {
    archivesName = "G-Core"
}

dependencies {
    implementation(project(":platforms:paper"))
}

val relocationRoot = "xyz.gortex.gmcplugins.core.libs"

// LICENSE pgJDBC лежит в корне META-INF его JAR и конфликтует по имени с другими; извлекаем его
// под отдельным путём. Лицензии ongres pgJDBC уже хранит в META-INF/licenses и попадают как есть.
val postgresqlLicense = tasks.register<Copy>("postgresqlLicense") {
    val runtime = configurations.named("runtimeClasspath")
    from(runtime.map { classpath ->
        zipTree(classpath.filter { it.name.startsWith("postgresql-") && it.name.endsWith(".jar") }.singleFile)
    }) {
        include("META-INF/LICENSE")
        eachFile { path = "META-INF/licenses/postgresql/LICENSE" }
        includeEmptyDirs = false
    }
    into(layout.buildDirectory.dir("third-party-licenses"))
}

tasks.named<ProcessResources>("processResources") {
    val pluginVersion = project.version.toString()
    inputs.property("version", pluginVersion)
    filesMatching("plugin.yml") {
        expand("version" to pluginVersion)
    }
}

tasks.named<ShadowJar>("shadowJar") {
    archiveClassifier = "legacy"
    from(rootProject.file("LICENSE")) {
        into("META-INF")
        rename { "LICENSE-G-Core.txt" }
    }
    from(rootProject.file("docs/public/third-party.md")) { into("META-INF/licenses") }
    from(layout.projectDirectory.dir("third-party-licenses")) {
        include("Adventure-MIT.txt", "Examination-MIT.txt", "Option-MIT.txt",
            "Gson-Apache-2.0.txt", "SnakeYAML-Apache-2.0.txt")
        into("META-INF/licenses")
    }
    // Лицензии встроенных HikariCP (Apache-2.0), MariaDB Connector/J (LGPL-2.1-or-later)
    // и pgJDBC (BSD-2-Clause, включая его собственные встроенные библиотеки).
    from(layout.projectDirectory.file("third-party-licenses/Apache-2.0.txt")) {
        into("META-INF/licenses/HikariCP")
    }
    from(layout.projectDirectory.file("third-party-licenses/LGPL-2.1.txt")) {
        into("META-INF/licenses/mariadb-java-client")
    }
    from(postgresqlLicense)
    // Jedis и redis-authx-core (MIT, Redis Inc.), Apache Commons Pool 2 (Apache-2.0, с NOTICE).
    from(layout.projectDirectory.file("third-party-licenses/Redis-MIT.txt")) {
        into("META-INF/licenses/jedis")
    }
    from(layout.projectDirectory.file("third-party-licenses/Redis-MIT.txt")) {
        into("META-INF/licenses/redis-authx-core")
    }
    from(layout.projectDirectory.file("third-party-licenses/Apache-2.0.txt")) {
        into("META-INF/licenses/commons-pool2")
    }
    from(layout.projectDirectory.file("third-party-licenses/commons-pool2-NOTICE.txt")) {
        into("META-INF/licenses/commons-pool2")
        rename { "NOTICE.txt" }
    }
    // Аннотации только для компиляции: в runtime JAR они не нужны.
    dependencies {
        exclude(dependency("com.google.auto.service:auto-service-annotations"))
        exclude(dependency("com.google.errorprone:error_prone_annotations"))
        exclude(dependency("org.jetbrains:annotations"))
        exclude(dependency("org.jspecify:jspecify"))
        exclude(dependency("org.checkerframework:checker-qual"))
        // SLF4J предоставляет сервер (1.7.30); HikariCP и MariaDB логируют через него.
        exclude(dependency("org.slf4j:slf4j-api"))
        // Ш1: Pub/Sub и AUTH работают без org.json (проверено задачей minimalJedisTest).
        exclude(dependency("org.json:json"))
    }
    relocate("net.kyori", "$relocationRoot.kyori")
    relocate("org.yaml.snakeyaml", "$relocationRoot.snakeyaml")
    relocate("com.google.gson", "$relocationRoot.gson")
    relocate("com.zaxxer.hikari", "$relocationRoot.hikari")
    relocate("org.postgresql", "$relocationRoot.postgresql")
    relocate("org.mariadb.jdbc", "$relocationRoot.mariadb")
    // Покрывает Jedis и redis-authx-core, включая ресурс redis/clients/jedis/pom.properties.
    relocate("redis.clients", "$relocationRoot.redis")
    relocate("org.apache.commons.pool2", "$relocationRoot.pool2")
    mergeServiceFiles()
    // Иначе одноимённые service-файлы разных библиотек отбрасываются до слияния.
    filesMatching("META-INF/services/**") {
        duplicatesStrategy = DuplicatesStrategy.INCLUDE
    }
    // Манифест не объявляет Multi-Release, поэтому версии для Java 9+ не нужны.
    exclude("META-INF/versions/**")
    exclude("module-info.class")
    exclude("META-INF/maven/**")
    exclude("META-INF/proguard/**")
    exclude("META-INF/native-image/**")
    // Драйверы создаются напрямую, без DriverManager; регистрация через ServiceLoader не нужна.
    exclude("META-INF/services/java.sql.Driver")
    // Корневые LICENSE зависимостей заменены файлами в META-INF/licenses.
    exclude("META-INF/LICENSE")
    exclude("META-INF/LICENSE.txt")
    exclude("META-INF/NOTICE.txt")
}

tasks.named("assemble") {
    dependsOn(tasks.named("shadowJar"))
}

// Проверка готового JAR: Java 8 bytecode, перемещённые библиотеки, отсутствие классов
// сервера и подставленная версия в plugin.yml.
val verifyLegacyJar = tasks.register("verifyLegacyJar") {
    group = "verification"
    description = "Checks the legacy plugin JAR layout."
    val jar = tasks.named<ShadowJar>("shadowJar").flatMap { it.archiveFile }
    inputs.file(jar)
    val expectedVersion = project.version.toString()
    doLast {
        val forbidden = listOf(
            "net/kyori/", "org/yaml/", "com/google/gson/",
            "org/bukkit/", "com/destroystokyo/", "io/papermc/", "net/md_5/",
            "org/junit/", "META-INF/versions/",
            "com/zaxxer/", "org/postgresql/", "org/mariadb/", "org/slf4j/", "org/sqlite/",
            "com/mysql/", "org/checkerframework/", "META-INF/services/java.sql.Driver",
            "redis/", "org/apache/commons/", "org/json/",
        )
        val problems = mutableListOf<String>()
        ZipFile(jar.get().asFile).use { zip ->
            val names = zip.entries().asSequence().map { it.name }.toList()
            for (name in names) {
                forbidden.firstOrNull { name.startsWith(it) }?.let { problems += "forbidden entry $name" }
                if (name.endsWith(".class")) {
                    zip.getInputStream(zip.getEntry(name)).use { input ->
                        val header = ByteArray(8)
                        if (input.read(header) == 8) {
                            val major = ((header[6].toInt() and 0xff) shl 8) or (header[7].toInt() and 0xff)
                            if (major > 52) problems += "$name has class file version $major"
                        }
                    }
                }
                if (name.startsWith("META-INF/services/")) {
                    val service = name.removePrefix("META-INF/services/")
                    if (forbidden.any { service.replace('.', '/').startsWith(it) }) {
                        problems += "service file is not relocated: $name"
                    }
                    val lines = zip.getInputStream(zip.getEntry(name)).bufferedReader().readLines()
                    lines.map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }.forEach { line ->
                        if (forbidden.any { line.replace('.', '/').startsWith(it) }) {
                            problems += "service $name names unrelocated $line"
                        }
                    }
                }
            }
            val required = listOf(
                "plugin.yml",
                "META-INF/LICENSE-G-Core.txt",
                "META-INF/licenses/third-party.md",
                "META-INF/licenses/Adventure-MIT.txt",
                "META-INF/licenses/Examination-MIT.txt",
                "META-INF/licenses/Option-MIT.txt",
                "META-INF/licenses/Gson-Apache-2.0.txt",
                "META-INF/licenses/SnakeYAML-Apache-2.0.txt",
                "locales/g-core/ru_RU.yml",
                "xyz/gortex/gmcplugins/core/paper/GCorePaperPlugin.class",
                "xyz/gortex/gmcplugins/core/libs/kyori/adventure/text/Component.class",
                "xyz/gortex/gmcplugins/core/libs/gson/Gson.class",
                "xyz/gortex/gmcplugins/core/libs/snakeyaml/Yaml.class",
                "xyz/gortex/gmcplugins/core/libs/hikari/HikariDataSource.class",
                "xyz/gortex/gmcplugins/core/libs/postgresql/Driver.class",
                "xyz/gortex/gmcplugins/core/libs/mariadb/Driver.class",
                "META-INF/licenses/HikariCP/Apache-2.0.txt",
                "META-INF/licenses/mariadb-java-client/LGPL-2.1.txt",
                "META-INF/licenses/postgresql/LICENSE",
                "xyz/gortex/gmcplugins/core/libs/redis/jedis/Jedis.class",
                "xyz/gortex/gmcplugins/core/libs/redis/jedis/pom.properties",
                "xyz/gortex/gmcplugins/core/libs/redis/authentication/core/Token.class",
                "xyz/gortex/gmcplugins/core/libs/pool2/impl/GenericObjectPool.class",
                "xyz/gortex/gmcplugins/core/messaging/redis/internal/RedisTransportFactory.class",
                "META-INF/licenses/jedis/Redis-MIT.txt",
                "META-INF/licenses/redis-authx-core/Redis-MIT.txt",
                "META-INF/licenses/commons-pool2/Apache-2.0.txt",
                "META-INF/licenses/commons-pool2/NOTICE.txt",
            )
            required.filterNot { it in names }.forEach { problems += "missing entry $it" }
            zip.getEntry("plugin.yml")?.let { entry ->
                val yaml = zip.getInputStream(entry).bufferedReader(Charsets.UTF_8).readText()
                if (!yaml.contains("version: '$expectedVersion'")) problems += "plugin.yml version is not $expectedVersion"
            }
        }
        if (problems.isNotEmpty()) {
            throw GradleException("Legacy JAR check failed:\n" + problems.joinToString("\n"))
        }
    }
}

tasks.named("check") {
    dependsOn(verifyLegacyJar)
}
