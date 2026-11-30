// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

plugins {
    id("gmc.java8-library-conventions")
}

dependencies {
    implementation(project(":g-core-api"))
    implementation(project(":g-core-runtime"))
    api(project(":g-core-data-spi"))
    implementation(libs.hikaricp)

    // Драйвер SQLite 3.34.0 — тот же, что встроен в Purpur 1.16.5; только для тестов.
    testImplementation(libs.sqlite.jdbc)
}
