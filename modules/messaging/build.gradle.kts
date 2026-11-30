// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

plugins {
    id("gmc.java8-library-conventions")
}

dependencies {
    api(project(":g-core-api"))
    api(project(":g-core-messaging-spi"))
    implementation(project(":g-core-runtime"))
    implementation(project(":modules:events"))
    implementation(libs.gson)

    testImplementation(project(":modules:scheduler"))
    testImplementation(project(":g-core-scheduler-spi"))
    testImplementation(project(":modules:config"))
}
