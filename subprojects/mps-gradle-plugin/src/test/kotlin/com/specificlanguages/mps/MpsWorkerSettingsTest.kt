package com.specificlanguages.mps

import com.specificlanguages.mps.internal.make.TestModules
import com.specificlanguages.mps.scenario.FakeMps
import java.io.File
import org.gradle.testkit.runner.TaskOutcome
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

/** Verifies [MpsExtension.maxHeapSize] and [MpsExtension.mpsProjectDirectories] across plugin-managed tasks. */
class MpsWorkerSettingsTest {
    @TempDir lateinit var projectDir: File

    @Test
    fun `mps maxHeapSize configures makeBuildSolutionsUsingBackend, updateModuleDeps, checkModuleDeps, and make tasks`() {
        val probeDir = projectDir.resolve("probe")
        projectDir.resolve(".mps").mkdirs()
        val modules = TestModules(projectDir)
        val sol = modules.solution("s1")
        val buildSol = modules.buildSolution(buildProjects = mapOf("main" to listOf(sol)))
        val buildSolPath = buildSol.relativeTo(projectDir).invariantSeparatorsPath

        projectDir.resolve("settings.gradle.kts").writeText("""rootProject.name = "max-heap-size-test"""")
        projectDir
            .resolve("build.gradle.kts")
            .writeText(
                """
                import com.specificlanguages.mps.MainBuild

                plugins {
                    `java-base`
                    id("com.specificlanguages.mps")
                }

                dependencies {
                    executeGenerators(files("${FakeMps.fakeExecuteGeneratorsJar.invariantSeparatorsPath}"))
                    mpsMakeWorker(
                        files(
                            "${FakeMps.probeWorkerJar.invariantSeparatorsPath}",
                            "${FakeMps.moduleDepsProbeWorkerJar.invariantSeparatorsPath}",
                        )
                    )
                }

                mps {
                    mpsHome = file("${FakeMps.home.invariantSeparatorsPath}")
                    javaLauncher = javaToolchains.launcherFor { }
                    pathVariables.put("probe.dir", file("${probeDir.invariantSeparatorsPath}"))
                    providers.gradleProperty("customHeap").orNull?.let { maxHeapSize = it }

                    builds {
                        create<MainBuild>("main") {
                            buildSolutionDescriptor = file("$buildSolPath")
                            antBuildScript = file("main.xml")
                            artifactsDirectory = layout.buildDirectory.dir("artifacts/main")
                        }
                    }

                    if (providers.gradleProperty("optIn").orNull == "true") {
                        makeModulesSeparately()
                    }
                }
                """
                    .trimIndent()
            )

        // Default (2g) on makeBuildSolutionsUsingBackend + updateModuleDeps + checkModuleDeps
        val defaultExec =
            runner(projectDir, ":generateAntBuildScripts", ":updateModuleDeps", ":checkModuleDeps").build()
        assertEquals(TaskOutcome.SUCCESS, defaultExec.task(":makeBuildSolutionsUsingBackend")?.outcome)
        assertEquals(TaskOutcome.SUCCESS, defaultExec.task(":updateModuleDeps")?.outcome)
        assertEquals(TaskOutcome.SUCCESS, defaultExec.task(":checkModuleDeps")?.outcome)
        val defaultRecords = readProbeRecords(probeDir)
        assertEquals(3, defaultRecords.size)
        for (record in defaultRecords) {
            assertEquals("-Xmx2g", record.getProperty("xmxArgs"))
        }

        // Custom (512m) on makeBuildSolutionsUsingBackend + updateModuleDeps + checkModuleDeps
        probeDir.resolve("records").deleteRecursively()
        val customExec =
            runner(projectDir, ":generateAntBuildScripts", ":updateModuleDeps", ":checkModuleDeps", "-PcustomHeap=512m")
                .build()
        assertEquals(TaskOutcome.SUCCESS, customExec.task(":makeBuildSolutionsUsingBackend")?.outcome)
        assertEquals(TaskOutcome.SUCCESS, customExec.task(":updateModuleDeps")?.outcome)
        assertEquals(TaskOutcome.SUCCESS, customExec.task(":checkModuleDeps")?.outcome)
        val customExecRecords = readProbeRecords(probeDir)
        assertEquals(3, customExecRecords.size)
        for (record in customExecRecords) {
            assertEquals("-Xmx512m", record.getProperty("xmxArgs"))
        }

        // Custom (512m) on makeBuildSolutionsUsingWorker and make_s1
        probeDir.resolve("records").deleteRecursively()
        val customMake =
            runner(projectDir, ":generateAntBuildScripts", ":make_s1", "-PoptIn=true", "-PcustomHeap=512m").build()
        assertEquals(TaskOutcome.SUCCESS, customMake.task(":makeBuildSolutionsUsingWorker")?.outcome)
        assertEquals(TaskOutcome.SUCCESS, customMake.task(":make_s1")?.outcome)
        val customMakeRecords = readProbeRecords(probeDir)
        assertEquals(2, customMakeRecords.size)
        for (record in customMakeRecords) {
            assertEquals("-Xmx512m", record.getProperty("xmxArgs"))
        }
    }

    @Test
    fun `mps mpsProjectDirectories defaults to MPS project directories of MPS builds and supports from and setFrom`() {
        val probeDir = projectDir.resolve("probe")
        val canonicalRoot = projectDir.canonicalFile
        val mainMpsProjectDir = projectDir.resolve("mps-main").apply { resolve(".mps").mkdirs() }
        val extraMpsProjectDir = projectDir.resolve("mps-extra").apply { resolve(".mps").mkdirs() }
        val replacementMpsProjectDir = projectDir.resolve("mps-only").apply { resolve(".mps").mkdirs() }

        projectDir.resolve("settings.gradle.kts").writeText("""rootProject.name = "mps-project-dirs-test"""")
        projectDir
            .resolve("build.gradle.kts")
            .writeText(
                """
                import com.specificlanguages.mps.MainBuild

                plugins {
                    `java-base`
                    id("com.specificlanguages.mps")
                }

                dependencies {
                    mpsMakeWorker(files("${FakeMps.moduleDepsProbeWorkerJar.invariantSeparatorsPath}"))
                }

                mps {
                    mpsHome = file("${FakeMps.home.invariantSeparatorsPath}")
                    javaLauncher = javaToolchains.launcherFor { }
                    maxHeapSize = "512m"
                    pathVariables.put("probe.dir", file("${probeDir.invariantSeparatorsPath}"))

                    builds {
                        create<MainBuild>("main") {
                            mpsProjectDirectory = layout.projectDirectory.dir("mps-main")
                            buildSolutionDescriptor = layout.projectDirectory.file("mps-main/build.msd")
                            antBuildScript = layout.projectDirectory.file("mps-main/build.xml")
                            artifactsDirectory = layout.buildDirectory.dir("artifacts/main")
                        }
                    }

                    when (providers.gradleProperty("mode").orNull) {
                        "append" -> mpsProjectDirectories.from(layout.projectDirectory.dir("mps-extra"))
                        "replace" -> mpsProjectDirectories.setFrom(layout.projectDirectory.dir("mps-only"))
                    }
                }
                """
                    .trimIndent()
            )

        fun runAndReadDirs(vararg extraArgs: String): Map<String, List<String>> {
            probeDir.resolve("records").deleteRecursively()
            val result = runner(projectDir, ":updateModuleDeps", ":checkModuleDeps", *extraArgs).build()
            assertEquals(TaskOutcome.SUCCESS, result.task(":updateModuleDeps")?.outcome)
            assertEquals(TaskOutcome.SUCCESS, result.task(":checkModuleDeps")?.outcome)
            return readProbeRecords(probeDir).associate { props ->
                val dirs =
                    props
                        .getProperty("mpsProjectDirectories")
                        .split(',')
                        .filter { it.isNotEmpty() }
                        .map { File(it).canonicalFile.relativeTo(canonicalRoot).invariantSeparatorsPath }
                props.getProperty("checkOnly") to dirs
            }
        }

        assertEquals(
            mapOf("false" to listOf(mainMpsProjectDir.name), "true" to listOf(mainMpsProjectDir.name)),
            runAndReadDirs(),
        )
        assertEquals(
            mapOf(
                "false" to listOf(mainMpsProjectDir.name, extraMpsProjectDir.name),
                "true" to listOf(mainMpsProjectDir.name, extraMpsProjectDir.name),
            ),
            runAndReadDirs("-Pmode=append"),
        )
        assertEquals(
            mapOf("false" to listOf(replacementMpsProjectDir.name), "true" to listOf(replacementMpsProjectDir.name)),
            runAndReadDirs("-Pmode=replace"),
        )
    }
}
