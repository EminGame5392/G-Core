// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

// Плагин-потребитель только для тестового стенда Purpur 1.16.5. Не публикуется и не входит
// в legacy JAR. Его поведение проверяется журналом сервера, поэтому порог покрытия
// модульными тестами к нему не применяется.
plugins {
    id("gmc.java8-library-conventions")
}

dependencyLocking {
    ignoredDependencies.add("com.destroystokyo.paper:paper-api")
}

dependencies {
    compileOnly(project(":g-core-api"))
    // Обычный потребитель видит Paper API целиком, включая его Adventure 4.7.0.
    compileOnly(libs.paper.api) {
        exclude(group = "junit")
        exclude(group = "org.hamcrest")
    }
}

tasks.named<ProcessResources>("processResources") {
    val pluginVersion = project.version.toString()
    inputs.property("version", pluginVersion)
    filesMatching("plugin.yml") {
        expand("version" to pluginVersion)
    }
}

tasks.named<Jar>("jar") {
    archiveBaseName = "G-CoreSmoke"
}

tasks.named("jacocoTestCoverageVerification") {
    enabled = false
}
