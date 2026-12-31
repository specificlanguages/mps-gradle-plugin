package com.specificlanguages.mps

import com.specificlanguages.mps.internal.MAX_PARALLEL_MPS_TASKS_PROPERTY
import com.specificlanguages.mps.internal.make.TestModules
import com.specificlanguages.mps.scenario.ConcurrencyProbe
import com.specificlanguages.mps.scenario.FakeMps
import java.io.File
import org.gradle.testkit.runner.TaskOutcome
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.containsString
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class SharedMpsParallelismTest {
    @TempDir lateinit var projectDir: File

    private val probeClassesJar: File
        get() = FakeMps.classesJar(ConcurrencyProbe::class.java)

    @Test
    fun `MakeTask, antGenerate, check, and custom opted-in tasks share maxParallelMpsTasks cap under Isolated Projects`() {
        val probeDir = projectDir.resolve("probe")
        ConcurrencyProbe.reset(probeDir.toPath(), /* barrierCount= */ null, /* holdMs= */ 300)

        writeMultiProjectSettings("makeProj", "antGenProj", "checkProj", "customProj")

        // :makeProj runs a MakeTask via ProbeMakeWorker
        val modules = TestModules(projectDir.resolve("makeProj"))
        val sol = modules.solution("m1")
        val buildSol = modules.buildSolution(buildProjects = mapOf("main" to listOf(sol)))
        projectDir
            .resolve("makeProj/build.gradle.kts")
            .writeText(
                gradleBuildScript(
                    buildSolutionPath = buildSol.relativeTo(projectDir.resolve("makeProj")).invariantSeparatorsPath,
                    buildName = "main",
                    useFakeWorker = true,
                    workerJar = FakeMps.probeWorkerJar,
                    preDependencies =
                        """mps.pathVariables.put("probe.dir", file("${probeDir.invariantSeparatorsPath}"))""",
                )
            )

        // :antGenProj runs antGenerateMain (RunAnt)
        writeAntProbeSubproject(
            name = "antGenProj",
            probeDir = probeDir,
            buildXml = antProbeXml(probeTarget = "generate", label = "antGenerate"),
            buildsBlock =
                """
                mps.builds {
                    create<com.specificlanguages.mps.MainBuild>("main") {
                        buildSolutionDescriptor = layout.projectDirectory.file("build.msd")
                        antBuildScript = layout.projectDirectory.file("build.xml")
                        artifactsDirectory = layout.buildDirectory.dir("artifacts/main")
                    }
                }
                """,
        )

        // :checkProj runs checkTests (RunAnt)
        writeAntProbeSubproject(
            name = "checkProj",
            probeDir = probeDir,
            buildXml = antProbeXml(probeTarget = "check", label = "checkTests"),
            buildsBlock =
                """
                mps.builds {
                    create<com.specificlanguages.mps.TestBuild>("tests") {
                        buildSolutionDescriptor = layout.projectDirectory.file("build.msd")
                        antBuildScript = layout.projectDirectory.file("build.xml")
                        artifactsDirectory = layout.buildDirectory.dir("artifacts/tests")
                    }
                }
                """,
        )

        // :customProj registers a custom JavaExec task opting into mps.parallelismService
        projectDir.resolve("customProj").mkdirs()
        projectDir
            .resolve("customProj/build.gradle.kts")
            .writeText(
                """
                plugins {
                    `java-base`
                    id("com.specificlanguages.mps")
                }

                tasks.register<JavaExec>("customMpsTask") {
                    usesService(mps.parallelismService)
                    javaLauncher = javaToolchains.launcherFor { }
                    classpath(files("${probeClassesJar.invariantSeparatorsPath}"))
                    mainClass = "${ConcurrencyProbe::class.java.name}"
                    args("${probeDir.invariantSeparatorsPath}", "custom")
                }
                """
                    .trimIndent()
            )

        val tasks =
            listOf(
                ":makeProj:make_m1",
                ":antGenProj:antGenerateMain",
                ":checkProj:checkTests",
                ":customProj:customMpsTask",
            )
        // Exclude the build solution make task and generate-step task so only the four probed tasks acquire the
        // service.
        val excludedPrereqs = arrayOf("-x", "generateBuildScripts", "-x", ":checkProj:generateTests")

        // Cap of 1 serializes all four task kinds across subprojects under Isolated Projects.
        val first =
            runner(
                    projectDir,
                    *tasks.toTypedArray(),
                    *excludedPrereqs,
                    "-P$MAX_PARALLEL_MPS_TASKS_PROPERTY=1",
                    "--max-workers=4",
                    "--parallel",
                    "--configuration-cache",
                    "-Dorg.gradle.unsafe.isolated-projects=true",
                )
                .build()
        for (task in tasks) {
            assertEquals(TaskOutcome.SUCCESS, first.task(task)?.outcome)
        }
        assertEquals(1L, ConcurrencyProbe.readPeak(probeDir.toPath()))

        // Configuration cache is reused when the property is unchanged and still enforces cap=1.
        ConcurrencyProbe.reset(probeDir.toPath(), /* barrierCount= */ null, /* holdMs= */ 300)
        val second =
            runner(
                    projectDir,
                    *tasks.toTypedArray(),
                    *excludedPrereqs,
                    "--rerun-tasks",
                    "-P$MAX_PARALLEL_MPS_TASKS_PROPERTY=1",
                    "--max-workers=4",
                    "--parallel",
                    "--configuration-cache",
                    "-Dorg.gradle.unsafe.isolated-projects=true",
                )
                .build()
        assertThat(second.output, containsString("Reusing configuration cache."))
        assertEquals(1L, ConcurrencyProbe.readPeak(probeDir.toPath()))

        // Raising the cap invalidates the configuration cache and allows 2 tasks to overlap at the barrier.
        ConcurrencyProbe.reset(probeDir.toPath(), /* barrierCount= */ 2, /* holdMs= */ 250)
        val third =
            runner(
                    projectDir,
                    *tasks.toTypedArray(),
                    *excludedPrereqs,
                    "--rerun-tasks",
                    "-P$MAX_PARALLEL_MPS_TASKS_PROPERTY=2",
                    "--max-workers=4",
                    "--parallel",
                    "--configuration-cache",
                    "-Dorg.gradle.unsafe.isolated-projects=true",
                )
                .build()
        assertThat(third.output, containsString("property '$MAX_PARALLEL_MPS_TASKS_PROPERTY' has changed"))
        assertEquals(2L, ConcurrencyProbe.readPeak(probeDir.toPath()))
    }

    @Test
    fun `assemble and custom RunAnt without usesService are not throttled by maxParallelMpsTasks=1`() {
        val probeDir = projectDir.resolve("probe")
        ConcurrencyProbe.reset(probeDir.toPath(), /* barrierCount= */ 2, /* holdMs= */ 150)

        writeMultiProjectSettings("checkProj", "assembleProj", "customAntProj")

        writeAntProbeSubproject(
            name = "checkProj",
            probeDir = probeDir,
            buildXml = antProbeXml(probeTarget = "check", label = "checkTests"),
            buildsBlock =
                """
                mps.builds {
                    create<com.specificlanguages.mps.TestBuild>("tests") {
                        buildSolutionDescriptor = layout.projectDirectory.file("build.msd")
                        antBuildScript = layout.projectDirectory.file("build.xml")
                        artifactsDirectory = layout.buildDirectory.dir("artifacts/tests")
                    }
                }
                """,
        )

        writeAntProbeSubproject(
            name = "assembleProj",
            probeDir = probeDir,
            buildXml = antProbeXml(probeTarget = "assemble", label = "assembleMain"),
            buildsBlock =
                """
                mps.builds {
                    create<com.specificlanguages.mps.MainBuild>("main") {
                        buildSolutionDescriptor = layout.projectDirectory.file("build.msd")
                        antBuildScript = layout.projectDirectory.file("build.xml")
                        artifactsDirectory = layout.buildDirectory.dir("artifacts/main")
                    }
                }
                """,
        )

        writeAntProbeSubproject(
            name = "customAntProj",
            probeDir = probeDir,
            buildXml = antProbeXml(probeTarget = "custom", label = "customAnt"),
            buildsBlock =
                """
                tasks.register<com.specificlanguages.mps.RunAnt>("customAnt") {
                    buildFile = layout.projectDirectory.file("build.xml")
                    targets = listOf("custom")
                }
                tasks.register<com.specificlanguages.mps.RunAnt>("cappedCustomAnt") {
                    usesService(mps.parallelismService)
                    buildFile = layout.projectDirectory.file("build.xml")
                    targets = listOf("custom")
                }
                """,
        )

        // Exclude the upstream build solution make task and generate-step tasks (which themselves require
        // parallelismService, even when disabled): otherwise checkTests can acquire the sole slot first and deadlock
        // assembleMain's prerequisites at the barrier.
        val excludedPrereqs = arrayOf("-x", "generateBuildScripts", "-x", ":checkProj:generateTests")

        // checkTests (capped) + assembleMain (uncapped) must pass a 2-party barrier even when cap=1.
        val assembleResult =
            runner(
                    projectDir,
                    ":checkProj:checkTests",
                    ":assembleProj:assembleMain",
                    *excludedPrereqs,
                    "-x",
                    ":assembleProj:generateMain",
                    "-P$MAX_PARALLEL_MPS_TASKS_PROPERTY=1",
                    "--max-workers=4",
                    "--parallel",
                )
                .build()
        assertEquals(TaskOutcome.SUCCESS, assembleResult.task(":checkProj:checkTests")?.outcome)
        assertEquals(TaskOutcome.SUCCESS, assembleResult.task(":assembleProj:assembleMain")?.outcome)
        assertEquals(2L, ConcurrencyProbe.readPeak(probeDir.toPath()))

        // checkTests (capped) + customAnt (uncapped RunAnt) must also pass a 2-party barrier when cap=1.
        ConcurrencyProbe.reset(probeDir.toPath(), /* barrierCount= */ 2, /* holdMs= */ 150)
        val customResult =
            runner(
                    projectDir,
                    ":checkProj:checkTests",
                    ":customAntProj:customAnt",
                    *excludedPrereqs,
                    "-P$MAX_PARALLEL_MPS_TASKS_PROPERTY=1",
                    "--max-workers=4",
                    "--parallel",
                )
                .build()
        assertEquals(TaskOutcome.SUCCESS, customResult.task(":checkProj:checkTests")?.outcome)
        assertEquals(TaskOutcome.SUCCESS, customResult.task(":customAntProj:customAnt")?.outcome)
        assertEquals(2L, ConcurrencyProbe.readPeak(probeDir.toPath()))

        // Opting custom RunAnt in via usesService(mps.parallelismService) serializes it with checkTests when cap=1.
        ConcurrencyProbe.reset(probeDir.toPath(), /* barrierCount= */ null, /* holdMs= */ 300)
        val cappedCustomResult =
            runner(
                    projectDir,
                    ":checkProj:checkTests",
                    ":customAntProj:cappedCustomAnt",
                    *excludedPrereqs,
                    "-P$MAX_PARALLEL_MPS_TASKS_PROPERTY=1",
                    "--max-workers=4",
                    "--parallel",
                )
                .build()
        assertEquals(TaskOutcome.SUCCESS, cappedCustomResult.task(":checkProj:checkTests")?.outcome)
        assertEquals(TaskOutcome.SUCCESS, cappedCustomResult.task(":customAntProj:cappedCustomAnt")?.outcome)
        assertEquals(1L, ConcurrencyProbe.readPeak(probeDir.toPath()))
    }

    private fun writeMultiProjectSettings(vararg subprojects: String) {
        val includes = subprojects.joinToString(", ") { "\"$it\"" }
        projectDir
            .resolve("settings.gradle.kts")
            .writeText(
                """
                rootProject.name = "shared-parallelism"
                include($includes)

                dependencyResolutionManagement {
                    repositories {
                        mavenCentral()
                    }
                }
                """
                    .trimIndent()
            )
    }

    private fun writeAntProbeSubproject(name: String, probeDir: File, buildXml: String, buildsBlock: String) {
        val dir = projectDir.resolve(name).apply { mkdirs() }
        dir.resolve("build.xml").writeText(buildXml)
        dir.resolve("build.gradle.kts")
            .writeText(
                """
                plugins {
                    `java-base`
                    id("com.specificlanguages.mps")
                }

                ${antLibrariesDeclaration()}

                dependencies {
                    executeGenerators(files())
                }

                mps {
                    mpsHome = layout.projectDirectory.dir("fake-mps")
                    javaLauncher = the<JavaToolchainService>().launcherFor { }
                    antClasspath.setFrom(antLibraries, files("${probeClassesJar.invariantSeparatorsPath}"))
                    pathVariables.put("probe.dir", file("${probeDir.invariantSeparatorsPath}"))
                }

                $buildsBlock
                """
                    .trimIndent()
            )
    }

    private fun antProbeXml(probeTarget: String, label: String): String {
        val noopTargets =
            listOf("clean", "generate", "assemble", "check", "custom")
                .filter { it != probeTarget }
                .joinToString("\n") { """    <target name="$it"/>""" }
        return """
            <project name="$label">
            $noopTargets
                <target name="$probeTarget">
                    <java classname="${ConcurrencyProbe::class.java.name}" fork="false" failonerror="true">
                        <arg value="${'$'}{probe.dir}"/>
                        <arg value="$label"/>
                    </java>
                </target>
            </project>
            """
            .trimIndent()
    }
}
