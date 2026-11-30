// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package gmc

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import org.gradle.testkit.runner.GradleRunner
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class QualityGateFunctionalTest {
    @TempDir
    lateinit var temporaryDirectory: Path

    @Test
    fun `source header gate rejects a missing header`() {
        val fixture = createFixture("missing-header")
        copyRepositoryFile("scripts/verify-source-headers.sh", fixture)
        copyRepositoryFile("config/quality/allowed-source-headers.txt", fixture)
        write(
            fixture.resolve("src/main/java/example/Broken.java"),
            "package example; public final class Broken {}\n",
        )
        write(
            fixture.resolve("build.gradle.kts"),
            """
            tasks.register<Exec>("verifySourceHeaders") {
                commandLine("sh", "scripts/verify-source-headers.sh")
            }
            """.trimIndent(),
        )

        val result = runner(fixture, "verifySourceHeaders").buildAndFail()

        assertTrue(result.output.contains("Broken.java"), result.output)
        assertTrue(result.output.contains("missing required source header"), result.output)
    }

    @Test
    fun `API gate rejects a public implementation type`() {
        val fixture = createApiFixture("public-implementation")
        writeApiBaseline(fixture)
        write(
            fixture.resolve("src/main/java/example/api/PublicImplementation.java"),
            """
            package example.api;
            public final class PublicImplementation {}
            """.trimIndent(),
        )

        val result = runner(fixture, "verifyApiSurface").buildAndFail()

        assertTrue(result.output.contains("PublicImplementation"), result.output)
        assertTrue(result.output.contains("API surface differs from baseline"), result.output)
    }

    @Test
    fun `API gate rejects a changed method descriptor`() {
        val fixture = createApiFixture("changed-signature")
        writeApiBaseline(fixture)
        write(
            fixture.resolve("src/main/java/example/api/Contract.java"),
            """
            package example.api;
            public interface Contract { String ping(); }
            """.trimIndent(),
        )

        val result = runner(fixture, "verifyApiSurface").buildAndFail()

        assertTrue(result.output.contains("descriptor: ()Ljava/lang/String;"), result.output)
        assertTrue(result.output.contains("API surface differs from baseline"), result.output)
    }

    private fun createApiFixture(name: String): Path {
        val fixture = createFixture(name)
        copyRepositoryFile("scripts/verify-api-surface.sh", fixture)
        write(
            fixture.resolve("build.gradle.kts"),
            """
            plugins { `java-library` }

            tasks.register<Exec>("verifyApiSurface") {
                dependsOn(tasks.named("classes"))
                commandLine(
                    "sh",
                    "scripts/verify-api-surface.sh",
                    layout.buildDirectory.dir("classes/java/main").get().asFile.absolutePath,
                    layout.projectDirectory.file("config/api/baseline.txt").asFile.absolutePath,
                    "${System.getProperty("java.home").replace('\\', '/')}/bin/javap",
                )
            }
            """.trimIndent(),
        )
        write(
            fixture.resolve("src/main/java/example/api/Contract.java"),
            """
            package example.api;
            public interface Contract { void ping(); }
            """.trimIndent(),
        )
        return fixture
    }

    private fun writeApiBaseline(fixture: Path) {
        write(
            fixture.resolve("config/api/baseline.txt"),
            """
            # Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
            # SPDX-License-Identifier: GPL-3.0-only

            CLASS example.api.Contract
            public interface example.api.Contract {
            public abstract void ping();
            descriptor: ()V
            }
            """.trimIndent() + "\n",
        )
    }

    private fun createFixture(name: String): Path {
        val fixture = Files.createDirectories(temporaryDirectory.resolve(name))
        write(fixture.resolve("settings.gradle.kts"), "rootProject.name = \"$name\"\n")
        return fixture
    }

    private fun copyRepositoryFile(relativePath: String, fixture: Path) {
        val source = repositoryRoot().resolve(relativePath)
        val target = fixture.resolve(relativePath)
        Files.createDirectories(target.parent)
        Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING)
    }

    private fun runner(fixture: Path, task: String): GradleRunner =
        GradleRunner.create()
            .withProjectDir(fixture.toFile())
            .withArguments(task, "--offline", "--stacktrace")
            .forwardOutput()

    private fun repositoryRoot(): Path =
        Path.of(requireNotNull(System.getProperty("gmc.repositoryRoot")))

    private fun write(path: Path, content: String) {
        Files.createDirectories(path.parent)
        Files.writeString(path, content)
    }
}
