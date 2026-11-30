// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package gmc

import java.nio.file.Files
import java.nio.file.Path
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Phase3StructureTest {
    private val repositoryRoot: Path =
        Path.of(requireNotNull(System.getProperty("gmc.repositoryRoot")))

    @Test
    fun `phase 3 modules are included without platform dependencies`() {
        val settings = Files.readString(repositoryRoot.resolve("settings.gradle.kts"))
        val modules = listOf(
            "g-core-scheduler-spi",
            "g-core-gui-spi",
            "modules:scheduler",
            "modules:gui",
            "integration-tests:phase-3",
        )

        modules.forEach { module ->
            assertTrue(settings.contains("\"$module\""), "missing module $module")
            val buildFile = repositoryRoot.resolve(module.replace(':', '/')).resolve("build.gradle.kts")
            assertTrue(Files.isRegularFile(buildFile), "missing build file for $module")
            val build = Files.readString(buildFile)
            assertFalse(build.contains("org.bukkit"), module)
            assertFalse(build.contains("io.papermc"), module)
            assertFalse(build.contains("com.velocitypowered"), module)
        }
    }
}
