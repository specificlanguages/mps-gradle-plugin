package com.specificlanguages.mps

import com.specificlanguages.mps.internal.make.MAX_PARALLEL_MAKE_TASKS_PROPERTY
import com.specificlanguages.mps.internal.make.TestModules
import com.specificlanguages.mps.scenario.FakeMakeWorker
import com.specificlanguages.mps.scenario.FakeMps
import com.specificlanguages.mps.scenario.ProbeMakeWorker
import java.io.File
import java.util.Properties
import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.containsString
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class ParallelMakeWorkersTest {
    @TempDir lateinit var projectDir: File

    private val probeWorkerJar: File
        get() = FakeMps.workerJar(ProbeMakeWorker::class.java, FakeMakeWorker::class.java)

    @Test
    fun `runs independent make tasks concurrently in isolated reusable worker directories up to maxParallelMakeTasks`() {
        val probeDir = projectDir.resolve("probe").apply { mkdirs() }
        probeDir.resolve("barrier.count").writeText("2")
        probeDir.resolve("hold.ms").writeText("250")

        val modules = TestModules(projectDir)
        val solutions = (1..4).map { modules.solution("s$it") }
        val buildSol = modules.buildSolution(buildProjects = mapOf("main" to solutions))
        writeSingleProjectBuild(buildSol.relativeTo(projectDir).invariantSeparatorsPath, probeDir)

        val workerBase = projectDir.resolve("build/tmp/mpsMakeWorker")
        val staleConfig =
            workerBase.resolve("worker-1/config/stale.xml").apply {
                parentFile.mkdirs()
                writeText("stale")
            }
        val staleSystem =
            workerBase.resolve("worker-1/system/log/idea.log").apply {
                parentFile.mkdirs()
                writeText("old log")
            }

        val result =
            runner(
                    ":make_s1",
                    ":make_s2",
                    ":make_s3",
                    ":make_s4",
                    "-P$MAX_PARALLEL_MAKE_TASKS_PROPERTY=2",
                    "--max-workers=4",
                )
                .build()

        for (i in 1..4) {
            assertEquals(TaskOutcome.SUCCESS, result.task(":make_s$i")?.outcome)
        }
        assertEquals(2L, probeDir.resolve("peak.txt").readText().trim().toLong())

        val records = readRecords(probeDir)
        assertEquals(4, records.size)
        assertEquals(2, records.map { it.getProperty("pid") }.toSet().size, "Expected 2 reused worker JVMs")

        val expectedConfigs =
            setOf("worker-1", "worker-2").map { workerBase.resolve("$it/config").canonicalPath }.toSet()
        val expectedSystems =
            setOf("worker-1", "worker-2").map { workerBase.resolve("$it/system").canonicalPath }.toSet()
        assertEquals(
            expectedConfigs,
            records.map { File(it.getProperty("ideaConfigPath")).canonicalPath }.toSet(),
        )
        assertEquals(
            expectedSystems,
            records.map { File(it.getProperty("ideaSystemPath")).canonicalPath }.toSet(),
        )
        assertFalse(staleConfig.exists(), "worker-1 config/ should be wiped when worker acquires slot")
        assertFalse(staleSystem.exists(), "worker-1 system/ should be wiped when worker acquires slot")
    }

    @Test
    fun `maxParallelMakeTasks=1 serializes make tasks into a single worker`() {
        val probeDir = projectDir.resolve("probe").apply { mkdirs() }
        probeDir.resolve("hold.ms").writeText("200")

        val modules = TestModules(projectDir)
        val solutions = (1..3).map { modules.solution("s$it") }
        val buildSol = modules.buildSolution(buildProjects = mapOf("main" to solutions))
        writeSingleProjectBuild(buildSol.relativeTo(projectDir).invariantSeparatorsPath, probeDir)

        val result =
            runner(":make_s1", ":make_s2", ":make_s3", "-P$MAX_PARALLEL_MAKE_TASKS_PROPERTY=1", "--max-workers=4")
                .build()

        for (i in 1..3) {
            assertEquals(TaskOutcome.SUCCESS, result.task(":make_s$i")?.outcome)
        }
        assertEquals(1L, probeDir.resolve("peak.txt").readText().trim().toLong())
        val records = readRecords(probeDir)
        assertEquals(1, records.map { it.getProperty("pid") }.toSet().size)
        val workerBase = projectDir.resolve("build/tmp/mpsMakeWorker")
        assertEquals(
            setOf(workerBase.resolve("worker-1/system").canonicalPath),
            records.map { File(it.getProperty("ideaSystemPath")).canonicalPath }.toSet(),
        )
    }

    @Test
    fun `BuildService caps concurrent make workers across subprojects under Isolated Projects and invalidates cache when property changes`() {
        val probeDir = projectDir.resolve("probe").apply { mkdirs() }
        probeDir.resolve("barrier.count").writeText("2")
        probeDir.resolve("hold.ms").writeText("250")

        projectDir.resolve("settings.gradle.kts").writeText("""include("a", "b")""")
        for (sub in listOf("a", "b")) {
            val modules = TestModules(projectDir.resolve(sub))
            val m1 = modules.solution("${sub}1")
            val m2 = modules.solution("${sub}2")
            val buildSol = modules.buildSolution(buildProjects = mapOf("main" to listOf(m1, m2)))
            projectDir
                .resolve("$sub/build.gradle.kts")
                .writeText(
                    probeBuildScript(
                        buildSolutionPath = buildSol.relativeTo(projectDir.resolve(sub)).invariantSeparatorsPath,
                        probeDir = probeDir,
                    )
                )
        }

        val first =
            runner(
                    ":a:make_a1",
                    ":a:make_a2",
                    ":b:make_b1",
                    ":b:make_b2",
                    "-P$MAX_PARALLEL_MAKE_TASKS_PROPERTY=2",
                    "--max-workers=4",
                    "--parallel",
                    "--configuration-cache",
                    "-Dorg.gradle.unsafe.isolated-projects=true",
                )
                .build()
        assertEquals(TaskOutcome.SUCCESS, first.task(":a:make_a1")?.outcome)
        assertEquals(TaskOutcome.SUCCESS, first.task(":b:make_b2")?.outcome)
        assertEquals(2L, probeDir.resolve("peak.txt").readText().trim().toLong())

        resetProbe(probeDir, barrierCount = 2, holdMs = 250)
        val second =
            runner(
                    ":a:make_a1",
                    ":a:make_a2",
                    ":b:make_b1",
                    ":b:make_b2",
                    "--rerun-tasks",
                    "-P$MAX_PARALLEL_MAKE_TASKS_PROPERTY=2",
                    "--max-workers=4",
                    "--parallel",
                    "--configuration-cache",
                    "-Dorg.gradle.unsafe.isolated-projects=true",
                )
                .build()
        assertThat(second.output, containsString("Reusing configuration cache."))
        assertEquals(TaskOutcome.SUCCESS, second.task(":a:make_a1")?.outcome)
        assertEquals(2L, probeDir.resolve("peak.txt").readText().trim().toLong())

        // Changing maxParallelMakeTasks invalidates the configuration cache and enforces the new cap.
        resetProbe(probeDir, barrierCount = null, holdMs = 200)
        val third =
            runner(
                    ":a:make_a1",
                    ":a:make_a2",
                    ":b:make_b1",
                    ":b:make_b2",
                    "--rerun-tasks",
                    "-P$MAX_PARALLEL_MAKE_TASKS_PROPERTY=1",
                    "--max-workers=4",
                    "--parallel",
                    "--configuration-cache",
                    "-Dorg.gradle.unsafe.isolated-projects=true",
                )
                .build()
        assertThat(third.output, containsString("property '$MAX_PARALLEL_MAKE_TASKS_PROPERTY' has changed"))
        assertEquals(1L, probeDir.resolve("peak.txt").readText().trim().toLong())
    }

    @Test
    fun `MakeTask maxHeapSize defaults to 2g and configures the worker JVM Xmx flag`() {
        val probeDir = projectDir.resolve("probe").apply { mkdirs() }
        val modules = TestModules(projectDir)
        val s1 = modules.solution("s1")
        val buildSol = modules.buildSolution(buildProjects = mapOf("main" to listOf(s1)))
        val buildSolutionPath = buildSol.relativeTo(projectDir).invariantSeparatorsPath

        writeSingleProjectBuild(buildSolutionPath, probeDir)
        assertEquals(TaskOutcome.SUCCESS, runner(":make_s1").build().task(":make_s1")?.outcome)
        val defaultRecord = readRecords(probeDir).single()
        assertTrue(
            defaultRecord.getProperty("xmxArgs").split(",").contains("-Xmx2g"),
            "Was: ${defaultRecord.getProperty("xmxArgs")}",
        )

        resetProbe(probeDir, barrierCount = null, holdMs = 0)
        writeSingleProjectBuild(
            buildSolutionPath,
            probeDir,
            extraConfig =
                """
                tasks.withType<com.specificlanguages.mps.MakeTask>().configureEach {
                    maxHeapSize = "512m"
                }
                """,
        )

        val result = runner(":make_s1", "--rerun-tasks").build()
        assertEquals(TaskOutcome.SUCCESS, result.task(":make_s1")?.outcome)

        val customRecord = readRecords(probeDir).single()
        assertTrue(
            customRecord.getProperty("xmxArgs").split(",").contains("-Xmx512m"),
            "Was: ${customRecord.getProperty("xmxArgs")}",
        )
    }

    private fun writeSingleProjectBuild(buildSolutionPath: String, probeDir: File, extraConfig: String = "") {
        projectDir.resolve("settings.gradle.kts").writeText("""rootProject.name = "parallel-workers"""")
        projectDir.resolve("build.gradle.kts").writeText(probeBuildScript(buildSolutionPath, probeDir, extraConfig))
    }

    private fun probeBuildScript(buildSolutionPath: String, probeDir: File, extraConfig: String = ""): String =
        gradleBuildScript(
            buildSolutionPath = buildSolutionPath,
            buildName = "main",
            useFakeWorker = true,
            workerJar = probeWorkerJar,
            extraTasks =
                """
                mpsDefaults.pathVariables.put("probe.dir", file("${probeDir.invariantSeparatorsPath}"))
                $extraConfig
                """
                    .trimIndent(),
        )

    private fun resetProbe(probeDir: File, barrierCount: Int?, holdMs: Long) {
        probeDir.resolve("active").deleteRecursively()
        probeDir.resolve("arrived").deleteRecursively()
        probeDir.resolve("records").deleteRecursively()
        probeDir.resolve("peak.txt").delete()
        val barrierFile = probeDir.resolve("barrier.count")
        if (barrierCount != null) barrierFile.writeText(barrierCount.toString()) else barrierFile.delete()
        probeDir.resolve("hold.ms").writeText(holdMs.toString())
    }

    private fun readRecords(probeDir: File): List<Properties> =
        probeDir
            .resolve("records")
            .listFiles { file -> file.extension == "properties" }
            .orEmpty()
            .map { file -> Properties().apply { file.inputStream().use(::load) } }

    private fun runner(vararg arguments: String): GradleRunner =
        GradleRunner.create().withProjectDir(projectDir).withPluginClasspath().withArguments(*arguments)
}
