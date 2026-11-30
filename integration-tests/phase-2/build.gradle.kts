// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

plugins {
    id("gmc.java8-library-conventions")
}

dependencies {
    testImplementation(project(":g-core-api"))
    testImplementation(project(":g-core-api-text"))
    testImplementation(project(":g-core-runtime"))
    testImplementation(project(":g-core-platform-spi"))
    testImplementation(project(":modules:config"))
    testImplementation(project(":modules:localization"))
    testImplementation(project(":modules:commands"))
    testImplementation(project(":modules:permissions"))
}
