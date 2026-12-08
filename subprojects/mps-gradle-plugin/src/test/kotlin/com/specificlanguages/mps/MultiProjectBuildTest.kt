package com.specificlanguages.mps

import java.io.File
import java.util.Properties
import java.util.zip.ZipFile
import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.*
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

/** Builds `mps-to-json-exporter`, which depends on `mps-json` as a Gradle project dependency, with real MPS. */
class MultiProjectBuildTest {

    companion object {
        private val TEST_PROJECTS_DIR = File("etc/test-projects")

        /** The cache root shared with the outer Gradle build, see [FullBuildTest]. */
        private val CACHE_ROOT =
            File(
                System.getProperty("test.mps-platform-cache.cacheRoot")
                    ?: error(
                        "System property 'test.mps-platform-cache.cacheRoot' is not set. " +
                            "Configure it in the build file via tasks.test { systemProperty(...) }."
                    )
            )
    }

    @Test
    fun `dependent project builds against artifacts of its project dependency`(@TempDir workDir: File) {
        TEST_PROJECTS_DIR.copyRecursively(workDir)
        val rootDir = workDir.resolve("multi-project")
        writeGradleProperties(rootDir)

        val setupResult = runner(rootDir, ":mps-to-json-exporter:setup").build()

        assertNotNull(setupResult.task(":mps-json:setup"), "setup of the project dependency should run")
        assertNull(setupResult.task(":mps-json:assembleMain"), "setup should not build the project dependency")
        assertTrue(
            workDir
                .resolve("mps-to-json-exporter/solutions/com.specificlanguages.dependencies/lib/jackson-databind.jar")
                .isFile,
            "setup should resolve bundled dependencies",
        )

        // The build solution of mps-to-json-exporter depends on the build solution of mps-json, which the build
        // solution make task loads from the sources of mps-json. That in turn depends on a solution of the MPS project
        // of mps-json that is not a build solution, which is loaded from its sources too.
        val generateResult = runner(rootDir, ":mps-to-json-exporter:generateBuildScripts").build()

        assertEquals(TaskOutcome.SUCCESS, generateResult.task(":mps-to-json-exporter:generateBuildScripts")?.outcome)
        val dependencyTasks = generateResult.tasks.map { it.path }.filter { it.startsWith(":mps-json:") }
        assertEquals(
            emptyList<String>(),
            dependencyTasks.filterNot { it == ":mps-json:setup" || it.startsWith(":mps-json:resolve") },
            "generating build scripts should not build the project dependency",
        )

        val ownGenerateResult = runner(rootDir, ":mps-json:generateBuildScripts").build()

        assertEquals(TaskOutcome.SUCCESS, ownGenerateResult.task(":mps-json:generateBuildScripts")?.outcome)
        assertFalse(
            workDir.resolve("mps-json/solutions/com.specificlanguages.json.build.common/source_gen").exists(),
            "the solution that the build solution of mps-json depends on should not be made",
        )

        val assembleResult = runner(rootDir, ":mps-to-json-exporter:assemble").build()

        assertEquals(
            TaskOutcome.SUCCESS,
            assembleResult.task(":mps-json:assembleMain")?.outcome,
            "the project dependency should be assembled",
        )
        assertNull(assembleResult.task(":mps-json:zip"), "the project dependency should not be packaged")
        // The build model of mps-to-json-exporter uses this location of the mps-json artifacts unless the
        // artifacts.com.specificlanguages.json property overrides it.
        assertFalse(
            workDir.resolve("mps-to-json-exporter/build/dependencies/com.specificlanguages.json").exists(),
            "the project dependency should not be extracted",
        )
        assertEquals(
            TaskOutcome.SUCCESS,
            assembleResult.task(":mps-to-json-exporter:assembleMain")?.outcome,
            "the dependent project should be assembled",
        )

        val zipFile = workDir.resolve("mps-to-json-exporter/build/distributions/mps-to-json-exporter-1.0.0-test.zip")
        assertTrue(zipFile.exists(), "ZIP file should be produced at ${zipFile.path}")

        val jarNames =
            ZipFile(zipFile).use { zip ->
                zip.entries()
                    .asSequence()
                    .map { it.name }
                    .filter { it.endsWith(".jar") }
                    .map { it.substringAfterLast("/") }
                    .toSet()
            }

        assertThat(
            "ZIP should contain the model2json language jar",
            jarNames,
            hasItem(containsString("com.specificlanguages.model2json")),
        )
    }

    private fun runner(projectDir: File, vararg arguments: String): GradleRunner =
        GradleRunner.create().withProjectDir(projectDir).withPluginClasspath().withArguments(*arguments)

    /**
     * Writes the property through [Properties] rather than as plain text: a Windows path contains backslashes, which
     * are escape characters in a properties file and are dropped when read back.
     */
    private fun writeGradleProperties(projectDir: File) {
        projectDir.resolve("gradle.properties").outputStream().use {
            val gradleProperties = Properties()
            gradleProperties["com.specificlanguages.mps-platform-cache.cacheRoot"] = CACHE_ROOT.absolutePath
            gradleProperties.store(it, null)
        }
    }
}
