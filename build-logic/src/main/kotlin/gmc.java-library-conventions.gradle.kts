// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.api.plugins.JavaPluginExtension
import org.gradle.api.tasks.bundling.AbstractArchiveTask
import org.gradle.api.tasks.compile.JavaCompile
import org.gradle.api.tasks.javadoc.Javadoc
import org.gradle.api.tasks.testing.Test
import org.gradle.external.javadoc.StandardJavadocDocletOptions
import org.gradle.testing.jacoco.plugins.JacocoPluginExtension
import org.gradle.testing.jacoco.tasks.JacocoCoverageVerification
import org.gradle.testing.jacoco.tasks.JacocoReport

plugins {
    `java-library`
    jacoco
}

val libraries = extensions.getByType<VersionCatalogsExtension>().named("libs")

extensions.configure<JavaPluginExtension> {
    withJavadocJar()
    withSourcesJar()
}

extensions.configure<JacocoPluginExtension> {
    toolVersion = libraries.findVersion("jacoco").get().requiredVersion
}

dependencies {
    add("testImplementation", platform(libraries.findLibrary("junit-bom").get()))
    add("testImplementation", libraries.findLibrary("junit-jupiter").get())
    add("testRuntimeOnly", libraries.findLibrary("junit-platform-launcher").get())
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
}

tasks.withType<Javadoc>().configureEach {
    (options as StandardJavadocDocletOptions).apply {
        charSet = "UTF-8"
        docEncoding = "UTF-8"
        encoding = "UTF-8"
    }
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
}

tasks.named<JacocoReport>("jacocoTestReport") {
    dependsOn(tasks.named("test"))
    reports {
        html.required = true
        xml.required = true
    }
}

tasks.named<JacocoCoverageVerification>("jacocoTestCoverageVerification") {
    dependsOn(tasks.named("test"))
    violationRules {
        rule {
            limit {
                counter = "LINE"
                value = "COVEREDRATIO"
                minimum = "0.80".toBigDecimal()
            }
        }
        if (project.name == "g-core-runtime") {
            rule {
                element = "PACKAGE"
                includes = listOf("xyz.gortex.gmcplugins.core.runtime.module")
                limit {
                    counter = "LINE"
                    value = "COVEREDRATIO"
                    minimum = "0.90".toBigDecimal()
                }
            }
            rule {
                element = "PACKAGE"
                includes = listOf("xyz.gortex.gmcplugins.core.runtime.reload")
                limit {
                    counter = "LINE"
                    value = "COVEREDRATIO"
                    minimum = "0.90".toBigDecimal()
                }
            }
        }
        if (project.path == ":modules:config") {
            rule {
                element = "CLASS"
                includes = listOf(
                    "xyz.gortex.gmcplugins.core.config.internal.yaml.SafeYamlReader",
                    "xyz.gortex.gmcplugins.core.config.internal.yaml.YamlSecurityLimits",
                )
                limit {
                    counter = "LINE"
                    value = "COVEREDRATIO"
                    minimum = "0.90".toBigDecimal()
                }
            }
        }
        if (project.path == ":modules:localization") {
            rule {
                element = "CLASS"
                includes = listOf(
                    "xyz.gortex.gmcplugins.core.localization.internal.DefaultLocalizationService",
                )
                limit {
                    counter = "LINE"
                    value = "COVEREDRATIO"
                    minimum = "0.90".toBigDecimal()
                }
            }
        }
        if (project.path == ":modules:permissions") {
            rule {
                element = "CLASS"
                includes = listOf(
                    "xyz.gortex.gmcplugins.core.permission.internal.DefaultPermissionService",
                )
                limit {
                    counter = "LINE"
                    value = "COVEREDRATIO"
                    minimum = "0.90".toBigDecimal()
                }
            }
        }
        if (project.path == ":modules:scheduler") {
            rule {
                element = "CLASS"
                includes = listOf(
                    "xyz.gortex.gmcplugins.core.scheduler.internal.DefaultSchedulerScope",
                    "xyz.gortex.gmcplugins.core.scheduler.internal.DefaultTaskHandle",
                )
                limit {
                    counter = "LINE"
                    value = "COVEREDRATIO"
                    minimum = "0.90".toBigDecimal()
                }
            }
        }
        if (project.path in setOf(":modules:data", ":modules:events", ":modules:messaging")) {
            rule {
                limit {
                    counter = "LINE"
                    value = "COVEREDRATIO"
                    minimum = "0.90".toBigDecimal()
                }
            }
        }
        if (project.path == ":modules:gui") {
            rule {
                element = "CLASS"
                includes = listOf(
                    "xyz.gortex.gmcplugins.core.gui.internal.DefaultGuiSession",
                )
                limit {
                    counter = "LINE"
                    value = "COVEREDRATIO"
                    minimum = "0.90".toBigDecimal()
                }
            }
        }
    }
}

tasks.named("check") {
    dependsOn(tasks.named("jacocoTestReport"))
    dependsOn(tasks.named("jacocoTestCoverageVerification"))
}

tasks.withType<AbstractArchiveTask>().configureEach {
    isPreserveFileTimestamps = false
    isReproducibleFileOrder = true
}
