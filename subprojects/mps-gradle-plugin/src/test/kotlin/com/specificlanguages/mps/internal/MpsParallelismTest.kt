package com.specificlanguages.mps.internal

import com.specificlanguages.mps.MainBuild
import com.specificlanguages.mps.MpsExtension
import com.specificlanguages.mps.RunAnt
import com.specificlanguages.mps.TestBuild
import com.specificlanguages.mps.internal.make.DefaultExtractModuleDeps
import com.specificlanguages.mps.internal.make.TestModules
import com.specificlanguages.mps.runner
import java.io.File
import org.gradle.api.GradleException
import org.gradle.api.internal.TaskInternal
import org.gradle.testfixtures.ProjectBuilder
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.matchesPattern
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir

class MpsParallelismTest {
    private fun giB(count: Long): Long = count * 1024L * 1024L * 1024L

    @Test
    fun `default formula picks min of cpu and memory caps`() {
        assertEquals(3, defaultMaxParallelMpsTasks(cpus = 12, physicalMemoryBytes = giB(96)))
        assertEquals(4, defaultMaxParallelMpsTasks(cpus = 16, physicalMemoryBytes = giB(32)))
        assertEquals(2, defaultMaxParallelMpsTasks(cpus = 16, physicalMemoryBytes = giB(16)))
        assertEquals(2, defaultMaxParallelMpsTasks(cpus = 8, physicalMemoryBytes = giB(16)))
        assertEquals(1, defaultMaxParallelMpsTasks(cpus = 4, physicalMemoryBytes = giB(16)))
    }

    @Test
    fun `default formula clamps small machines, zero cpus, missing memory, and huge memory safely`() {
        assertEquals(1, defaultMaxParallelMpsTasks(cpus = 2, physicalMemoryBytes = giB(7)))
        assertEquals(1, defaultMaxParallelMpsTasks(cpus = 8, physicalMemoryBytes = giB(8)))
        assertEquals(1, defaultMaxParallelMpsTasks(cpus = 0, physicalMemoryBytes = giB(64)))
        assertEquals(1, defaultMaxParallelMpsTasks(cpus = -4, physicalMemoryBytes = giB(64)))
        assertEquals(1, defaultMaxParallelMpsTasks(cpus = 16, physicalMemoryBytes = null))
        assertEquals(1, defaultMaxParallelMpsTasks(cpus = 16, physicalMemoryBytes = 0L))
        assertEquals(1, defaultMaxParallelMpsTasks(cpus = 16, physicalMemoryBytes = -1L))
        assertEquals(3, defaultMaxParallelMpsTasks(cpus = 12, physicalMemoryBytes = Long.MAX_VALUE))
        assertEquals(
            Int.MAX_VALUE / 4,
            defaultMaxParallelMpsTasks(cpus = Int.MAX_VALUE, physicalMemoryBytes = Long.MAX_VALUE),
        )
    }

    @Test
    fun `hostPhysicalMemoryBytes returns positive host memory`() {
        val memoryBytes = hostPhysicalMemoryBytes()
        assertNotNull(memoryBytes)
        assertTrue(memoryBytes!! > 0L)
    }

    @Test
    fun `registerMpsParallelismService uses default formula when property is unset`(@TempDir workDir: File) {
        val project = ProjectBuilder.builder().withProjectDir(workDir).build()
        project.plugins.apply("com.specificlanguages.mps")

        val registration = project.gradle.sharedServices.registrations.getByName(MPS_TASK_SLOT_SERVICE_NAME)
        val expected = defaultMaxParallelMpsTasks(Runtime.getRuntime().availableProcessors(), hostPhysicalMemoryBytes())
        assertEquals(expected, registration.maxParallelUsages.get())
        assertEquals(
            registration.service,
            project.extensions.getByType(MpsExtension::class.java).parallelismService,
        )
    }

    @Test
    fun `parseMaxParallelMpsTasks accepts positive integers and trims whitespace`() {
        assertEquals(1, parseMaxParallelMpsTasks("1"))
        assertEquals(4, parseMaxParallelMpsTasks("4"))
        assertEquals(3, parseMaxParallelMpsTasks(" 3 \t"))
    }

    @Test
    fun `parseMaxParallelMpsTasks rejects empty, zero, negative, and non-integer values`() {
        for (invalid in listOf("", "   ", "0", "-1", "abc", "2.5", "999999999999")) {
            val failure =
                assertThrows<GradleException>("Expected failure for '$invalid'") {
                    parseMaxParallelMpsTasks(invalid)
                }
            assertThat(failure.message, containsString(MAX_PARALLEL_MPS_TASKS_PROPERTY))
            assertThat(failure.message, containsString(invalid))
        }
    }

    @Test
    fun `registerMpsParallelismService configures maxParallelUsages from property`(@TempDir workDir: File) {
        workDir.resolve("gradle.properties").writeText("$MAX_PARALLEL_MPS_TASKS_PROPERTY=5\n")
        val project = ProjectBuilder.builder().withProjectDir(workDir).build()
        project.plugins.apply("com.specificlanguages.mps")

        val registration = project.gradle.sharedServices.registrations.getByName(MPS_TASK_SLOT_SERVICE_NAME)
        assertEquals(5, registration.maxParallelUsages.get())
    }

    @Test
    fun `invalid maxParallelMpsTasks property fails configuration cleanly`(@TempDir workDir: File) {
        writePluginProject(workDir, projectName = "invalid-cap")

        for (invalid in listOf("0", "abc", "")) {
            val result = runner(workDir, "help", "-P$MAX_PARALLEL_MPS_TASKS_PROPERTY=$invalid").buildAndFail()

            assertThat(result.output, containsString(MAX_PARALLEL_MPS_TASKS_PROPERTY))
            assertThat(result.output, containsString("'$invalid'"))
        }
    }

    @Test
    fun `logs resolved parallelism cap and source at info level`(@TempDir workDir: File) {
        writePluginProject(workDir, projectName = "cap-log")

        val defaultResult = runner(workDir, "help", "--info").build()
        assertThat(
            defaultResult.output,
            matchesPattern(
                """(?s).*MPS task parallelism cap set to \d+ \(default for \d+ CPUs and \d+\.\d+ GiB memory\)\..*"""
            ),
        )

        val overrideResult = runner(workDir, "help", "-P$MAX_PARALLEL_MPS_TASKS_PROPERTY=4", "--info").build()
        assertThat(
            overrideResult.output,
            containsString("MPS task parallelism cap set to 4 (Gradle property $MAX_PARALLEL_MPS_TASKS_PROPERTY=4)."),
        )
    }

    @Test
    fun `wires shared parallelism service to MPS-running tasks only`(@TempDir workDir: File) {
        val modules = TestModules(workDir)
        val s1 = modules.solution("s1")
        val t1 = modules.solution("t1")
        val buildSol = modules.buildSolution(buildProjects = mapOf("main" to listOf(s1), "tests" to listOf(t1)))

        val project = ProjectBuilder.builder().withProjectDir(workDir).build()
        project.plugins.apply("com.specificlanguages.mps")
        val mps = project.extensions.getByType(MpsExtension::class.java)
        mps.builds.create("main", MainBuild::class.java) {
            buildSolutionDescriptor.set(buildSol)
            antBuildScript.set(workDir.resolve("main.xml"))
            artifactsDirectory.set(workDir.resolve("build/artifacts/main"))
        }
        mps.builds.create("tests", TestBuild::class.java) {
            buildSolutionDescriptor.set(buildSol)
            antBuildScript.set(workDir.resolve("tests.xml"))
            artifactsDirectory.set(workDir.resolve("build/artifacts/tests"))
        }
        mps.makeModulesSeparately()
        val customAnt = project.tasks.register("customAnt", RunAnt::class.java).get()
        project.tasks.register("customExtract", DefaultExtractModuleDeps::class.java).get()

        val service = mps.parallelismService

        val cappedTasks =
            listOf(
                "makeBuildSolutionsUsingBackend",
                "makeBuildSolutionsUsingWorker",
                "make_s1",
                "make_t1",
                "updateModuleDeps",
                "checkModuleDeps",
                "customExtract",
                "antGenerateMain",
                "antGenerateTests",
                "checkTests",
            )
        for (name in cappedTasks) {
            val task = project.tasks.getByName(name)
            assertTrue(
                (task as TaskInternal).requiredServices.isServiceRequired(service),
                "Expected task '$name' to use the shared parallelism service",
            )
        }

        val uncappedTasks =
            listOf(
                project.tasks.getByName("generateAntBuildScripts"),
                project.tasks.getByName("assembleMain"),
                customAnt,
            )
        for (task in uncappedTasks) {
            assertFalse(
                (task as TaskInternal).requiredServices.isServiceRequired(service),
                "Expected task '${task.name}' not to use the shared parallelism service by default",
            )
        }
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
