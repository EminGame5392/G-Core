// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

plugins {
    id("gmc.java8-library-conventions")
}

dependencies {
    implementation(project(":g-core-api"))
    compileOnly(libs.luckperms.api)
    testImplementation(libs.luckperms.api)
}
