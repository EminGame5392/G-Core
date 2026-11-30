// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

plugins {
    id("gmc.java8-library-conventions")
}

// Paper 1.16.5 несёт свои Adventure 4.7.0, SnakeYAML 1.27 и Gson 2.8.0. Адаптер не должен
// компилироваться против них: в legacy JAR эти пакеты перемещены, и вызов Paper-метода с
// типом Adventure сломался бы при загрузке. Поэтому они исключаются из Paper API.
fun ExternalModuleDependency.withoutBundledLibraries() {
    exclude(group = "net.kyori")
    exclude(group = "org.yaml")
    exclude(group = "com.google.code.gson")
    // json-simple 1.1.1 ошибочно объявляет junit 4.10 compile-зависимостью.
    exclude(group = "junit")
    exclude(group = "org.hamcrest")
}

// Gradle записывает уникальный snapshot в lock-файл как `-SNAPSHOT` и затем конфликтует
// с timestamp-версией. Точную сборку закрепляют timestamp в каталоге и SHA-256 в
// verification metadata, поэтому paper-api исключён только из dependency locking.
dependencyLocking {
    ignoredDependencies.add("com.destroystokyo.paper:paper-api")
}

dependencies {
    implementation(project(":g-core-api"))
    implementation(project(":g-core-api-text"))
    implementation(project(":g-core-runtime"))
    implementation(project(":g-core-platform-spi"))
    implementation(project(":g-core-scheduler-spi"))
    implementation(project(":g-core-gui-spi"))
    implementation(project(":modules:config"))
    implementation(project(":modules:localization"))
    implementation(project(":modules:permissions"))
    implementation(project(":modules:commands"))
    implementation(project(":modules:scheduler"))
    implementation(project(":modules:gui"))
    implementation(project(":g-core-data-spi"))
    implementation(project(":modules:data"))
    implementation(project(":g-core-messaging-spi"))
    implementation(project(":modules:events"))
    implementation(project(":modules:messaging"))
    implementation(project(":modules:messaging-redis"))
    // Встраиваются с relocation (Д1). SQLite и MySQL Connector/J берутся с сервера Purpur.
    runtimeOnly(libs.postgresql)
    runtimeOnly(libs.mariadb.java.client)
    implementation(libs.adventure.text.serializer.gson)
    implementation(libs.gson)

    compileOnly(libs.paper.api) { withoutBundledLibraries() }
    testImplementation(libs.paper.api) { withoutBundledLibraries() }
}
