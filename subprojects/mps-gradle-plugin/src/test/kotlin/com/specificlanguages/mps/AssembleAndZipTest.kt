package com.specificlanguages.mps

import java.io.File
import java.util.zip.ZipFile
import org.gradle.testkit.runner.TaskOutcome
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.hasItem
import org.hamcrest.Matchers.hasItems
import org.hamcrest.Matchers.not
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class AssembleAndZipTest {

    @Test
    fun `assemble runs all main builds without running zip, while zip packages only published main builds`(
        @TempDir projectDir: File
    ) {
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

        val firstAssemble =
            runner(projectDir, "assemble", "-x", "generateAntBuildScripts", "--configuration-cache").build()

        assertEquals(TaskOutcome.SUCCESS, firstAssemble.task(":assembleMain")?.outcome)
        assertEquals(TaskOutcome.SUCCESS, firstAssemble.task(":assembleSandboxes")?.outcome)
        assertNull(firstAssemble.task(":zip"), "assemble should not run zip")
        assertEquals(TaskOutcome.SUCCESS, firstAssemble.task(":assemble")?.outcome)
        assertTrue(projectDir.resolve("build/artifacts/main/main.txt").isFile)
        assertTrue(projectDir.resolve("build/artifacts/sandboxes/sandbox.txt").isFile)

        val zipFile = projectDir.resolve("build/distributions/test-project-1.0.zip")
        assertFalse(zipFile.exists(), "assemble should not create the zip archive")

        val secondAssemble =
            runner(projectDir, "assemble", "-x", "generateAntBuildScripts", "--configuration-cache").build()
        assertThat(secondAssemble.output, containsString("Reusing configuration cache."))
        assertNull(secondAssemble.task(":zip"))

        val zipResult = runner(projectDir, "zip", "-x", "generateAntBuildScripts", "--configuration-cache").build()
        assertEquals(TaskOutcome.SUCCESS, zipResult.task(":assembleMain")?.outcome)
        assertNull(zipResult.task(":assembleSandboxes"))
        assertEquals(TaskOutcome.SUCCESS, zipResult.task(":zip")?.outcome)
        assertTrue(zipFile.isFile, "zip archive should exist after running zip")
        val zipEntries =
            ZipFile(zipFile).use { zip -> zip.entries().toList().filterNot { it.isDirectory }.map { it.name } }
        assertThat(zipEntries, contains("main/main.txt"))

        val zipDryRun = runner(projectDir, "zip", "--dry-run").build().output.lines()
        assertThat(zipDryRun, hasItems(":assembleMain SKIPPED", ":zip SKIPPED"))
        assertThat(zipDryRun, not(hasItem(":assembleSandboxes SKIPPED")))

        val buildDryRun = runner(projectDir, "build", "--dry-run").build().output.lines()
        assertThat(
            buildDryRun,
            hasItems(
                ":assembleMain SKIPPED",
                ":assembleSandboxes SKIPPED",
                ":assemble SKIPPED",
                ":build SKIPPED",
            ),
        )
        assertThat(buildDryRun, not(hasItem(":zip SKIPPED")))
    }

    @Test
    fun `assemble runs when the only main build is unpublished and zip has no source`(@TempDir projectDir: File) {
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

        val assembleResult =
            runner(projectDir, "assemble", "-x", "generateAntBuildScripts", "--configuration-cache").build()

        assertEquals(TaskOutcome.SUCCESS, assembleResult.task(":assembleSandboxes")?.outcome)
        assertNull(assembleResult.task(":zip"))
        assertEquals(TaskOutcome.SUCCESS, assembleResult.task(":assemble")?.outcome)
        assertTrue(projectDir.resolve("build/artifacts/sandboxes/sandbox.txt").isFile)
        assertFalse(projectDir.resolve("build/distributions/test-project-1.0.zip").exists())

        val zipResult = runner(projectDir, "zip", "-x", "generateAntBuildScripts", "--configuration-cache").build()
        assertEquals(TaskOutcome.NO_SOURCE, zipResult.task(":zip")?.outcome)
        assertNull(zipResult.task(":assembleSandboxes"))
        assertFalse(projectDir.resolve("build/distributions/test-project-1.0.zip").exists())

        val zipDryRun = runner(projectDir, "zip", "--dry-run").build().output.lines()
        assertThat(zipDryRun, hasItem(":zip SKIPPED"))
        assertThat(zipDryRun, not(hasItem(":assembleSandboxes SKIPPED")))
    }

    @Test
    fun `publishing components mps runs zip`(@TempDir projectDir: File) {
        writeAntTestGradleBuild(
            projectDir,
            projectName = "test-project",
            imports =
                listOf(
                    "com.specificlanguages.mps.MainBuild",
                    "org.gradle.api.publish.PublishingExtension",
                    "org.gradle.api.publish.maven.MavenPublication",
                ),
            body =
                """
                apply(plugin = "maven-publish")
                group = "com.example"
                version = "1.0"

                mps.builds {
                    create<MainBuild>("main") {
                        buildSolutionDescriptor = file("main.msd")
                        antBuildScript = layout.projectDirectory.file("main.xml")
                        artifactsDirectory = layout.buildDirectory.dir("artifacts/main")
                    }
                }

                extensions.configure<PublishingExtension> {
                    publications {
                        create<MavenPublication>("mps") {
                            from(components["mps"])
                        }
                    }
                    repositories {
                        maven {
                            name = "localTest"
                            url = uri(layout.buildDirectory.dir("repo"))
                        }
                    }
                }
                """,
        )
        writeAntBuildScript(projectDir.resolve("main.xml"), "main.txt")

        val publishDryRun =
            runner(projectDir, "publishMpsPublicationToLocalTestRepository", "--dry-run").build().output.lines()
        assertThat(
            publishDryRun,
            hasItems(":assembleMain SKIPPED", ":zip SKIPPED", ":publishMpsPublicationToLocalTestRepository SKIPPED"),
        )
    }

    @Test
    fun `non-plugin consumer requesting zip artifact runs producer zip`(@TempDir rootDir: File) {
        rootDir
            .resolve("settings.gradle.kts")
            .writeText(
                """
                rootProject.name = "consumer-zip-test"
                include("producer", "consumer")

                dependencyResolutionManagement {
                    repositories {
                        mavenCentral()
                    }
                }
                """
                    .trimIndent()
            )
        val producerDir = rootDir.resolve("producer").apply { mkdirs() }
        producerDir
            .resolve("build.gradle.kts")
            .writeText(
                """
                import com.specificlanguages.mps.MainBuild

                plugins {
                    `java-base`
                    id("com.specificlanguages.mps")
                }

                """
                    .trimIndent() +
                    antClasspathBuildScript("""mpsHome = layout.projectDirectory.dir("fake-mps")""") +
                    "\n\n" +
                    """
                    version = "1.0"

                    mps.builds {
                        create<MainBuild>("main") {
                            buildSolutionDescriptor = file("main.msd")
                            antBuildScript = layout.projectDirectory.file("main.xml")
                            artifactsDirectory = layout.buildDirectory.dir("artifacts/main")
                        }
                    }
                    """
                        .trimIndent() +
                    "\n"
            )
        writeAntBuildScript(producerDir.resolve("main.xml"), "main.txt")

        val consumerDir = rootDir.resolve("consumer").apply { mkdirs() }
        consumerDir
            .resolve("build.gradle.kts")
            .writeText(
                """
                val mpsZip = configurations.create("mpsZip")

                dependencies {
                    mpsZip(project(":producer")) {
                        artifact {
                            type = "zip"
                        }
                    }
                }

                tasks.register("consumeZip") {
                    val files = mpsZip.incoming.files
                    inputs.files(files)
                    doLast {
                        println("consumed=" + files.files.map { it.name })
                    }
                }
                """
                    .trimIndent()
            )

        val result =
            runner(rootDir, ":consumer:consumeZip", "-x", ":producer:generateAntBuildScripts", "--configuration-cache")
                .build()
        assertEquals(TaskOutcome.SUCCESS, result.task(":producer:assembleMain")?.outcome)
        assertEquals(TaskOutcome.SUCCESS, result.task(":producer:zip")?.outcome)
        assertEquals(TaskOutcome.SUCCESS, result.task(":consumer:consumeZip")?.outcome)
        assertThat(result.output, containsString("consumed=[producer-1.0.zip]"))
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
}
