// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

plugins {
    id("gmc.java8-library-conventions")
}

dependencies {
    testImplementation(project(":g-core-api"))
    testImplementation(project(":g-core-messaging-spi"))
    testImplementation(project(":modules:events"))
    testImplementation(project(":modules:messaging"))
    testImplementation(project(":modules:messaging-redis"))
    testImplementation(libs.testcontainers)
}

// Требует Docker. В `check` только компилируется, чтобы сборка без Docker оставалась зелёной.
tasks.named<Test>("test") {
    enabled = false
}

val containerTest = tasks.register<Test>("containerTest") {
    group = "verification"
    description = "Runs Phase 5 messaging tests on Redis 7 in Docker."
    val testSourceSet = sourceSets.named("test").get()
    testClassesDirs = testSourceSet.output.classesDirs
    classpath = testSourceSet.runtimeClasspath
    shouldRunAfter(tasks.named("test"))
}

tasks.named("check") {
    dependsOn(tasks.named("compileTestJava"))
}
