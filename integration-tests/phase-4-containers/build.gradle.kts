// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

plugins {
    id("gmc.java8-library-conventions")
}

dependencies {
    testImplementation(project(":g-core-api"))
    testImplementation(project(":g-core-data-spi"))
    testImplementation(project(":modules:data"))
    testImplementation(libs.testcontainers.postgresql)
    testImplementation(libs.testcontainers.mysql)
    testImplementation(libs.testcontainers.mariadb)
    testRuntimeOnly(libs.postgresql)
    testRuntimeOnly(libs.mariadb.java.client)
    // Та же версия, что встроена в Purpur 1.16.5; protobuf нужен только X DevAPI.
    testRuntimeOnly(libs.mysql.connector.java) {
        exclude(group = "com.google.protobuf")
    }
}

// Требует Docker. В `check` только компилируется, чтобы сборка без Docker оставалась зелёной (Д6).
tasks.named<Test>("test") {
    enabled = false
}

val containerTest = tasks.register<Test>("containerTest") {
    group = "verification"
    description = "Runs Phase 4 data tests on MySQL 8.4, MariaDB 11.4 and PostgreSQL 16 in Docker."
    val testSourceSet = sourceSets.named("test").get()
    testClassesDirs = testSourceSet.output.classesDirs
    classpath = testSourceSet.runtimeClasspath
    shouldRunAfter(tasks.named("test"))
}

tasks.named("check") {
    dependsOn(tasks.named("compileTestJava"))
}
