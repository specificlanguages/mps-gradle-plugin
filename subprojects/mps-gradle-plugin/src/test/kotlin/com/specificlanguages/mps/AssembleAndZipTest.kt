package com.specificlanguages.mps

import java.io.File
import java.util.zip.ZipFile
import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.hasItem
import org.hamcrest.Matchers.hasItems
import org.hamcrest.Matchers.not
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class AssembleAndZipTest {

    @Test
    fun `assemble runs unpublished main build while zip excludes it`(@TempDir projectDir: File) {
        writeAntTestGradleBuild(
            projectDir,
            projectName = "test-project",
            imports = listOf("com.specificlanguages.mps.MainBuild"),
            body =
                """
                version = "1.0"

                mps.builds {
                    create<MainBuild>("main") {
                        buildSolutionDescriptor = file("main.msd")
                        antBuildScript = layout.projectDirectory.file("main.xml")
                        artifactsDirectory = layout.buildDirectory.dir("artifacts/main")
                    }
                    create<MainBuild>("sandboxes") {
                        published = false
                        buildSolutionDescriptor = file("sandboxes.msd")
                        antBuildScript = layout.projectDirectory.file("sandboxes.xml")
                        artifactsDirectory = layout.buildDirectory.dir("artifacts/sandboxes")
                    }
                }
                """,
        )
        writeAntBuildScript(projectDir.resolve("main.xml"), "main.txt")
        writeAntBuildScript(projectDir.resolve("sandboxes.xml"), "sandbox.txt")

        val first = runner(projectDir, "assemble", "-x", "generateBuildScripts", "--configuration-cache").build()

        assertEquals(TaskOutcome.SUCCESS, first.task(":assembleMain")?.outcome)
        assertEquals(TaskOutcome.SUCCESS, first.task(":assembleSandboxes")?.outcome)
        assertEquals(TaskOutcome.SUCCESS, first.task(":zip")?.outcome)
        assertEquals(TaskOutcome.SUCCESS, first.task(":assemble")?.outcome)
        assertTrue(projectDir.resolve("build/artifacts/main/main.txt").isFile)
        assertTrue(projectDir.resolve("build/artifacts/sandboxes/sandbox.txt").isFile)

        val zipFile = projectDir.resolve("build/distributions/test-project-1.0.zip")
        assertTrue(zipFile.isFile, "zip archive should exist")
        val zipEntries =
            ZipFile(zipFile).use { zip -> zip.entries().toList().filterNot { it.isDirectory }.map { it.name } }
        assertThat(zipEntries, contains("main/main.txt"))

        val second = runner(projectDir, "assemble", "-x", "generateBuildScripts", "--configuration-cache").build()
        assertThat(second.output, containsString("Reusing configuration cache."))

        val zipDryRun = runner(projectDir, "zip", "--dry-run").build().output.lines()
        assertThat(zipDryRun, hasItems(":assembleMain SKIPPED", ":zip SKIPPED"))
        assertThat(zipDryRun, not(hasItem(":assembleSandboxes SKIPPED")))

        val buildDryRun = runner(projectDir, "build", "--dry-run").build().output.lines()
        assertThat(
            buildDryRun,
            hasItems(
                ":assembleMain SKIPPED",
                ":assembleSandboxes SKIPPED",
                ":zip SKIPPED",
                ":assemble SKIPPED",
                ":build SKIPPED",
            ),
        )
    }

    @Test
    fun `assemble runs when the only main build is unpublished`(@TempDir projectDir: File) {
        writeAntTestGradleBuild(
            projectDir,
            projectName = "test-project",
            imports = listOf("com.specificlanguages.mps.MainBuild"),
            body =
                """
                version = "1.0"

                mps.builds {
                    create<MainBuild>("sandboxes") {
                        published = false
                        buildSolutionDescriptor = file("sandboxes.msd")
                        antBuildScript = layout.projectDirectory.file("sandboxes.xml")
                        artifactsDirectory = layout.buildDirectory.dir("artifacts/sandboxes")
                    }
                }
                """,
        )
        writeAntBuildScript(projectDir.resolve("sandboxes.xml"), "sandbox.txt")

        val result = runner(projectDir, "assemble", "-x", "generateBuildScripts", "--configuration-cache").build()

        assertEquals(TaskOutcome.SUCCESS, result.task(":assembleSandboxes")?.outcome)
        assertEquals(TaskOutcome.NO_SOURCE, result.task(":zip")?.outcome)
        assertEquals(TaskOutcome.SUCCESS, result.task(":assemble")?.outcome)
        assertTrue(projectDir.resolve("build/artifacts/sandboxes/sandbox.txt").isFile)
        assertFalse(projectDir.resolve("build/distributions/test-project-1.0.zip").exists())

        val zipDryRun = runner(projectDir, "zip", "--dry-run").build().output.lines()
        assertThat(zipDryRun, hasItem(":zip SKIPPED"))
        assertThat(zipDryRun, not(hasItem(":assembleSandboxes SKIPPED")))
    }

    private fun writeAntBuildScript(file: File, markerFileName: String) {
        file.writeText(
            """
            <project name="${file.nameWithoutExtension}">
                <target name="generate" />
                <target name="clean">
                    <delete dir="${'$'}{build.layout}" />
                </target>
                <target name="assemble">
                    <mkdir dir="${'$'}{build.layout}" />
                    <echo file="${'$'}{build.layout}/$markerFileName" message="ok" />
                </target>
            </project>
            """
                .trimIndent()
        )
    }

    private fun runner(projectDir: File, vararg arguments: String): GradleRunner =
        GradleRunner.create().withProjectDir(projectDir).withPluginClasspath().withArguments(*arguments)
}
