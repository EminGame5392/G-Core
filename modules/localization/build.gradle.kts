// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

plugins {
    id("gmc.java8-library-conventions")
}

dependencies {
    implementation(project(":g-core-api"))
    implementation(project(":g-core-api-text"))
    implementation(project(":g-core-runtime"))
    implementation(project(":modules:config"))
    implementation(libs.adventure.minimessage)
}
