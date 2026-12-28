package com.specificlanguages.mps

import java.io.File
import java.util.zip.ZipFile
import org.gradle.testkit.runner.TaskOutcome
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.hasItem
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class FullBuildTest {

    companion object {
        private val TEST_PROJECT_DIR = File("etc/test-projects/mps-json")
    }

    @Test
    fun `full build produces ZIP with expected jars`(@TempDir workDir: File) {
        TEST_PROJECT_DIR.copyRecursively(workDir)
        writeMpsCacheGradleProperties(workDir)

        val result = runner(workDir, "zip").build()

        assertEquals(
            TaskOutcome.SUCCESS,
            result.task(":generateBuildScripts")?.outcome,
            "generateBuildScripts should succeed",
        )
        assertEquals(
            TaskOutcome.SUCCESS,
            result.task(":generateMain")?.outcome,
            "generate task should succeed",
        )
        assertEquals(
            TaskOutcome.SUCCESS,
            result.task(":assembleMain")?.outcome,
            "assemble task should succeed",
        )
        assertEquals(
            TaskOutcome.SUCCESS,
            result.task(":zip")?.outcome,
            "zip task should succeed",
        )

        val zipFile = workDir.resolve("build/distributions/mps-json-1.0.0-test.zip")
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
            "ZIP should contain the language jar",
            jarNames,
            hasItem(containsString("com.specificlanguages.json")),
        )
    }
}
