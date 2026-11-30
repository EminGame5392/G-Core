// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

import org.gradle.api.GradleException
import org.gradle.api.tasks.Exec
import org.gradle.api.tasks.wrapper.Wrapper
import org.gradle.jvm.toolchain.JavaLanguageVersion
import org.gradle.jvm.toolchain.JavaToolchainService

plugins {
    base
}

group = providers.gradleProperty("gmcGroup").get()
version = providers.gradleProperty("gmcVersion").get()

allprojects {
    group = rootProject.group
    version = rootProject.version

    dependencyLocking {
        lockAllConfigurations()
    }
}

tasks.named<Wrapper>("wrapper") {
    gradleVersion = "9.8.2"
    distributionType = Wrapper.DistributionType.BIN
    distributionSha256Sum = "21bd5da2de49b642904077f38c0efdc7778e92b3ed0889392dca61b97e389607"
}

val verifySourceHeaders = tasks.register<Exec>("verifySourceHeaders") {
    group = "verification"
    description = "Verifies mandatory author and license headers in source files."
    workingDir = rootDir
    commandLine("sh", layout.projectDirectory.file("scripts/verify-source-headers.sh"))
}

val verifyApiSurface = tasks.register<Exec>("verifyApiSurface") {
    group = "verification"
    description = "Compares the Java 8 public API against the Phase 5 baseline."
    dependsOn(":g-core-api:classes")
    workingDir = rootDir
    doFirst {
        val toolchains = project(":g-core-api").extensions.getByType<JavaToolchainService>()
        val java8 = toolchains.launcherFor {
            languageVersion = JavaLanguageVersion.of(8)
        }.get()
        commandLine(
            "sh",
            layout.projectDirectory.file("scripts/verify-api-surface.sh"),
            project(":g-core-api").layout.buildDirectory.dir("classes/java/main").get().asFile,
            layout.projectDirectory.file("config/api/g-core-api-1.0.0-phase-5.txt"),
            java8.metadata.installationPath.file("bin/javap"),
        )
    }
}

val verifyApiTextSurface = tasks.register<Exec>("verifyApiTextSurface") {
    group = "verification"
    description = "Compares the Java 8 Adventure extension API against the Phase 3 baseline."
    dependsOn(":g-core-api-text:classes")
    workingDir = rootDir
    doFirst {
        val toolchains = project(":g-core-api-text").extensions.getByType<JavaToolchainService>()
        val java8 = toolchains.launcherFor {
            languageVersion = JavaLanguageVersion.of(8)
        }.get()
        commandLine(
            "sh",
            layout.projectDirectory.file("scripts/verify-api-surface.sh"),
            project(":g-core-api-text").layout.buildDirectory.dir("classes/java/main").get().asFile,
            layout.projectDirectory.file("config/api/g-core-api-text-1.0.0-phase-3.txt"),
            java8.metadata.installationPath.file("bin/javap"),
        )
    }
}

val apiCompatibilityCheck = tasks.register("apiCompatibilityCheck") {
    group = "verification"
    description = "Builds and verifies the stable G-Core API surface."
    dependsOn(":g-core-api:jar")
    dependsOn(verifyApiSurface)
    dependsOn(verifyApiTextSurface)
}

val integrationTest = tasks.register("integrationTest") {
    group = "verification"
    description = "Runs the fake-platform, Phase 2, Phase 3, Phase 4 SQLite and Phase 5 messaging integration tests."
    dependsOn(":g-core-platform-spi:test")
    dependsOn(":integration-tests:phase-2:test")
    dependsOn(":integration-tests:phase-3:test")
    dependsOn(":integration-tests:phase-4:test")
    dependsOn(":integration-tests:phase-5:test")
}

tasks.register("jmh") {
    group = "verification"
    description = "Reports benchmark availability for the current phase."
    doLast {
        logger.lifecycle("SKIPPED: not available before Phase 7")
    }
}

tasks.register("buildAllDistributions") {
    group = "build"
    description = "Reports distribution availability for the current phase."
    doLast {
        logger.lifecycle("SKIPPED: not available before Phase 7")
    }
}

tasks.register("verifyRelease") {
    group = "verification"
    description = "Rejects releases until server distributions are implemented."
    doLast {
        throw GradleException("G-Core distributions are not implemented; release is forbidden")
    }
}

subprojects {
    pluginManager.withPlugin("base") {
        val subprojectCheck = tasks.named("check")
        rootProject.tasks.named("check") {
            dependsOn(subprojectCheck)
        }
    }
}

tasks.named("check") {
    dependsOn(gradle.includedBuild("build-logic").task(":test"))
    dependsOn(verifySourceHeaders)
    dependsOn(apiCompatibilityCheck)
}
