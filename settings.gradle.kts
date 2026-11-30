// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

import org.gradle.api.initialization.resolve.RepositoriesMode

pluginManagement {
    includeBuild("build-logic")
    repositories {
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        mavenCentral()
        // Только Paper API 1.16.5 и его parent POM; остальное — из Maven Central.
        exclusiveContent {
            forRepository {
                maven("https://repo.papermc.io/repository/maven-public/") {
                    name = "papermc"
                }
            }
            filter {
                includeModule("com.destroystokyo.paper", "paper-api")
                includeModule("com.destroystokyo.paper", "paper-parent")
            }
        }
    }
}

rootProject.name = "g-core"

if (providers.gradleProperty("velocityJar").isPresent) {
    include("platforms:velocity")
}

include(
    "g-core-api",
    "g-core-api-text",
    "g-core-runtime",
    "g-core-platform-spi",
    "g-core-scheduler-spi",
    "g-core-gui-spi",
    "g-core-data-spi",
    "g-core-messaging-spi",
    "modules:config",
    "modules:localization",
    "modules:commands",
    "modules:permissions",
    "modules:scheduler",
    "modules:gui",
    "modules:data",
    "modules:events",
    "modules:messaging",
    "modules:messaging-redis",
    "integrations:luckperms",
    "platforms:paper",
    "distributions:legacy",
    "integration-tests:phase-2",
    "integration-tests:phase-3",
    "integration-tests:phase-4",
    "integration-tests:phase-4-containers",
    "integration-tests:phase-5",
    "integration-tests:phase-5-containers",
    "integration-tests:legacy-smoke",
)
