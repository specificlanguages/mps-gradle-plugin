package com.specificlanguages.mps.internal.make

import java.io.File
import org.gradle.api.GradleException
import org.gradle.testfixtures.ProjectBuilder
import org.gradle.testkit.runner.GradleRunner
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.matchesPattern
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir

class MakeParallelismTest {
    private fun giB(count: Long): Long = count * 1024L * 1024L * 1024L

    @Test
    fun `default formula picks min of cpu and memory caps`() {
        assertEquals(3, defaultMaxParallelMakeTasks(cpus = 12, physicalMemoryBytes = giB(96)))
        assertEquals(4, defaultMaxParallelMakeTasks(cpus = 16, physicalMemoryBytes = giB(32)))
        assertEquals(2, defaultMaxParallelMakeTasks(cpus = 16, physicalMemoryBytes = giB(16)))
        assertEquals(2, defaultMaxParallelMakeTasks(cpus = 8, physicalMemoryBytes = giB(16)))
        assertEquals(1, defaultMaxParallelMakeTasks(cpus = 4, physicalMemoryBytes = giB(16)))
    }

    @Test
    fun `default formula clamps small machines, zero cpus, missing memory, and huge memory safely`() {
        assertEquals(1, defaultMaxParallelMakeTasks(cpus = 2, physicalMemoryBytes = giB(7)))
        assertEquals(1, defaultMaxParallelMakeTasks(cpus = 8, physicalMemoryBytes = giB(8)))
        assertEquals(1, defaultMaxParallelMakeTasks(cpus = 0, physicalMemoryBytes = giB(64)))
        assertEquals(1, defaultMaxParallelMakeTasks(cpus = -4, physicalMemoryBytes = giB(64)))
        assertEquals(1, defaultMaxParallelMakeTasks(cpus = 16, physicalMemoryBytes = null))
        assertEquals(1, defaultMaxParallelMakeTasks(cpus = 16, physicalMemoryBytes = 0L))
        assertEquals(1, defaultMaxParallelMakeTasks(cpus = 16, physicalMemoryBytes = -1L))
        assertEquals(3, defaultMaxParallelMakeTasks(cpus = 12, physicalMemoryBytes = Long.MAX_VALUE))
        assertEquals(
            Int.MAX_VALUE / 4,
            defaultMaxParallelMakeTasks(cpus = Int.MAX_VALUE, physicalMemoryBytes = Long.MAX_VALUE),
        )
    }

    @Test
    fun `hostPhysicalMemoryBytes returns positive host memory`() {
        val memoryBytes = hostPhysicalMemoryBytes()
        assertNotNull(memoryBytes)
        assertTrue(memoryBytes!! > 0L)
    }

    @Test
    fun `registerMakeWorkerSlot uses default formula when property is unset`(@TempDir workDir: File) {
        val project = ProjectBuilder.builder().withProjectDir(workDir).build()
        project.plugins.apply("com.specificlanguages.mps")

        val registration = project.gradle.sharedServices.registrations.getByName("mpsMakeWorkerSlot")
        val expected =
            defaultMaxParallelMakeTasks(Runtime.getRuntime().availableProcessors(), hostPhysicalMemoryBytes())
        assertEquals(expected, registration.maxParallelUsages.get())
    }

    @Test
    fun `parseMaxParallelMakeTasks accepts positive integers and trims whitespace`() {
        assertEquals(1, parseMaxParallelMakeTasks("1"))
        assertEquals(4, parseMaxParallelMakeTasks("4"))
        assertEquals(3, parseMaxParallelMakeTasks(" 3 \t"))
    }

    @Test
    fun `parseMaxParallelMakeTasks rejects empty, zero, negative, and non-integer values`() {
        for (invalid in listOf("", "   ", "0", "-1", "abc", "2.5", "999999999999")) {
            val failure =
                assertThrows<GradleException>("Expected failure for '$invalid'") {
                    parseMaxParallelMakeTasks(invalid)
                }
            assertThat(failure.message, containsString(MAX_PARALLEL_MAKE_TASKS_PROPERTY))
            assertThat(failure.message, containsString(invalid))
        }
    }

    @Test
    fun `registerMakeWorkerSlot configures maxParallelUsages from property`(@TempDir workDir: File) {
        workDir.resolve("gradle.properties").writeText("$MAX_PARALLEL_MAKE_TASKS_PROPERTY=5\n")
        val project = ProjectBuilder.builder().withProjectDir(workDir).build()
        project.plugins.apply("com.specificlanguages.mps")

        val registration = project.gradle.sharedServices.registrations.getByName("mpsMakeWorkerSlot")
        assertEquals(5, registration.maxParallelUsages.get())
    }

    @Test
    fun `invalid maxParallelMakeTasks property fails configuration cleanly`(@TempDir workDir: File) {
        writePluginProject(workDir, projectName = "invalid-cap")

        for (invalid in listOf("0", "abc", "")) {
            val result =
                GradleRunner.create()
                    .withProjectDir(workDir)
                    .withPluginClasspath()
                    .withArguments("help", "-P$MAX_PARALLEL_MAKE_TASKS_PROPERTY=$invalid")
                    .buildAndFail()

            assertThat(result.output, containsString(MAX_PARALLEL_MAKE_TASKS_PROPERTY))
            assertThat(result.output, containsString("'$invalid'"))
        }
    }

    @Test
    fun `logs resolved parallelism cap and source at info level`(@TempDir workDir: File) {
        writePluginProject(workDir, projectName = "cap-log")

        val defaultResult =
            GradleRunner.create().withProjectDir(workDir).withPluginClasspath().withArguments("help", "--info").build()
        assertThat(
            defaultResult.output,
            matchesPattern(
                """(?s).*MPS make task parallelism cap set to \d+ \(default for \d+ CPUs and \d+\.\d+ GiB memory\)\..*"""
            ),
        )

        val overrideResult =
            GradleRunner.create()
                .withProjectDir(workDir)
                .withPluginClasspath()
                .withArguments("help", "-P$MAX_PARALLEL_MAKE_TASKS_PROPERTY=4", "--info")
                .build()
        assertThat(
            overrideResult.output,
            containsString(
                "MPS make task parallelism cap set to 4 (Gradle property $MAX_PARALLEL_MAKE_TASKS_PROPERTY=4)."
            ),
        )
    }

    private fun writePluginProject(workDir: File, projectName: String) {
        workDir.resolve("settings.gradle.kts").writeText("""rootProject.name = "$projectName"""")
        workDir
            .resolve("build.gradle.kts")
            .writeText(
                """
                plugins {
                    id("com.specificlanguages.mps")
                }
                """
                    .trimIndent()
            )
    }
}
