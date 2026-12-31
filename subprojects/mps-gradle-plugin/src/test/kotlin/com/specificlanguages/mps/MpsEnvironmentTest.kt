package com.specificlanguages.mps

import com.specificlanguages.mps.internal.make.TestModules
import com.specificlanguages.mps.scenario.FakeMps
import java.io.File
import org.gradle.api.Task
import org.gradle.testfixtures.ProjectBuilder
import org.gradle.testkit.runner.TaskOutcome
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.hasItems
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir

/**
 * Verifies [MpsExtension.environment] propagation across all plugin-owned tasks and narrowed task interface contracts.
 */
class MpsEnvironmentTest {
    @TempDir lateinit var projectDir: File

    @Test
    fun `mps environment overlays inherited variables on RunAnt and lets per-task environment override it`() {
        projectDir
            .resolve("build.xml")
            .writeText(
                """
                <project name="env">
                    <property environment="env"/>
                    <target name="echo">
                        <echo message="MPS_TEST_ENV=${'$'}{env.MPS_TEST_ENV}"/>
                        <echo message="MPS_OVERRIDE=${'$'}{env.MPS_OVERRIDE}"/>
                        <condition property="path.present" value="true" else="false">
                            <isset property="env.PATH"/>
                        </condition>
                        <echo message="PATH_PRESENT=${'$'}{path.present}"/>
                    </target>
                </project>
                """
                    .trimIndent()
            )
        writeAntTestGradleBuild(
            projectDir,
            projectName = "mps-environment-ant-test",
            imports = listOf("com.specificlanguages.mps.RunAnt"),
            body =
                """
                mps {
                    environment.put("MPS_TEST_ENV", "from-extension")
                    environment.put("MPS_OVERRIDE", "from-extension")
                }

                tasks.register<RunAnt>("echoEnv") {
                    buildFile = layout.projectDirectory.file("build.xml")
                    targets = listOf("echo")
                    environment.put("MPS_OVERRIDE", "from-task")
                }
                """,
        )

        val lines = runner(projectDir, "echoEnv").build().output.lines().map(String::trim)
        assertThat(
            lines,
            hasItems(
                "[echo] MPS_TEST_ENV=from-extension",
                "[echo] MPS_OVERRIDE=from-task",
                "[echo] PATH_PRESENT=true",
            ),
        )
    }

    @Test
    fun `mps environment overlays inherited variables on makeBuildSolutionsUsingBackend`() {
        val probeDir = projectDir.resolve("probe")
        val modules = TestModules(projectDir)
        val solution = modules.solution("a")
        val buildSol = modules.buildSolution(buildProjects = mapOf("main" to listOf(solution)))
        val buildSolPath = buildSol.relativeTo(projectDir).invariantSeparatorsPath

        projectDir.resolve("settings.gradle.kts").writeText("""rootProject.name = "env-exec-gen"""")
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
                }

                mps {
                    mpsHome = file("${FakeMps.home.invariantSeparatorsPath}")
                    javaLauncher = javaToolchains.launcherFor { }
                    pathVariables.put("probe.dir", file("${probeDir.invariantSeparatorsPath}"))
                    providers.gradleProperty("testEnv").orNull?.let { environment.put("MPS_TEST_ENV", it) }

                    builds {
                        create<MainBuild>("main") {
                            buildSolutionDescriptor = file("$buildSolPath")
                            antBuildScript = file("main.xml")
                            artifactsDirectory = layout.buildDirectory.dir("artifacts/main")
                        }
                    }
                }
                """
                    .trimIndent()
            )

        val defaultResult = runner(projectDir, ":generateAntBuildScripts").build()
        assertEquals(TaskOutcome.SUCCESS, defaultResult.task(":makeBuildSolutionsUsingBackend")?.outcome)

        val defaultProps = readProbeRecords(probeDir).single()
        assertEquals(null, defaultProps.getProperty("env.MPS_TEST_ENV"))
        assertEquals("true", defaultProps.getProperty("env.PATH_PRESENT"))

        val overlayResult = runner(projectDir, ":generateAntBuildScripts", "-PtestEnv=from-extension-exec-gen").build()
        assertEquals(TaskOutcome.SUCCESS, overlayResult.task(":makeBuildSolutionsUsingBackend")?.outcome)

        val overlayProps = readProbeRecords(probeDir).single()
        assertEquals("from-extension-exec-gen", overlayProps.getProperty("env.MPS_TEST_ENV"))
        assertEquals("true", overlayProps.getProperty("env.PATH_PRESENT"))
    }

    @Test
    fun `mps environment overlays inherited variables on MakeBuildSolutions and MakeModuleCycle in make-worker mode`() {
        val probeDir = projectDir.resolve("probe")
        val modules = TestModules(projectDir)
        val solution = modules.solution("s1")
        val buildSol = modules.buildSolution(buildProjects = mapOf("main" to listOf(solution)))
        val buildSolPath = buildSol.relativeTo(projectDir).invariantSeparatorsPath

        projectDir.resolve("settings.gradle.kts").writeText("""rootProject.name = "env-make-worker"""")
        projectDir
            .resolve("build.gradle.kts")
            .writeText(
                """
                import com.specificlanguages.mps.MainBuild
                import com.specificlanguages.mps.MakeBuildSolutions
                import com.specificlanguages.mps.MakeModuleCycle
                import com.specificlanguages.mps.MakeTask

                plugins {
                    `java-base`
                    id("com.specificlanguages.mps")
                }

                dependencies {
                    mpsMakeWorker(files("${FakeMps.probeWorkerJar.invariantSeparatorsPath}"))
                }

                mps {
                    mpsHome = file("${FakeMps.home.invariantSeparatorsPath}")
                    javaLauncher = javaToolchains.launcherFor { }
                    pathVariables.put("probe.dir", file("${probeDir.invariantSeparatorsPath}"))
                    environment.put("MPS_TEST_ENV", providers.gradleProperty("testEnv").orElse("from-extension-worker"))

                    builds {
                        create<MainBuild>("main") {
                            buildSolutionDescriptor = file("$buildSolPath")
                            antBuildScript = file("main.xml")
                            artifactsDirectory = layout.buildDirectory.dir("artifacts/main")
                        }
                    }

                    makeModulesSeparately()
                }

                tasks.withType<MakeTask>().configureEach {
                    maxHeapSize = "512m"
                }
                tasks.named<MakeBuildSolutions>("makeBuildSolutionsUsingWorker") {
                    maxHeapSize = "512m"
                }
                tasks.withType<MakeModuleCycle>().configureEach {
                    maxHeapSize = "512m"
                }
                """
                    .trimIndent()
            )

        val result = runner(projectDir, ":make_s1", ":generateAntBuildScripts").build()
        assertEquals(TaskOutcome.SUCCESS, result.task(":make_s1")?.outcome)
        assertEquals(TaskOutcome.SUCCESS, result.task(":makeBuildSolutionsUsingWorker")?.outcome)

        val records = readProbeRecords(probeDir)
        assertEquals(2, records.size)
        for (record in records) {
            assertEquals("from-extension-worker", record.getProperty("env.MPS_TEST_ENV"))
            assertEquals("true", record.getProperty("env.PATH_PRESENT"))
            assertEquals("-Xmx512m", record.getProperty("xmxArgs"))
        }

        // Changing mps.environment must not invalidate MakeTask up-to-date checks (@Internal).
        val upToDateResult = runner(projectDir, ":make_s1", "-PtestEnv=different-value").build()
        assertEquals(TaskOutcome.UP_TO_DATE, upToDateResult.task(":make_s1")?.outcome)
    }

    @Test
    fun `mps environment overlays inherited variables on ExtractModuleDeps`() {
        val probeDir = projectDir.resolve("probe")
        projectDir.resolve(".mps").mkdirs()

        projectDir.resolve("settings.gradle.kts").writeText("""rootProject.name = "env-extract-deps"""")
        projectDir
            .resolve("build.gradle.kts")
            .writeText(
                """
                import com.specificlanguages.mps.ExtractModuleDeps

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
                    pathVariables.put("probe.dir", file("${probeDir.invariantSeparatorsPath}"))
                    environment.put("MPS_TEST_ENV", "from-extension-extract")
                }

                tasks.withType<ExtractModuleDeps>().configureEach {
                    maxHeapSize = "512m"
                }
                """
                    .trimIndent()
            )

        val result = runner(projectDir, ":updateModuleDeps", ":checkModuleDeps").build()
        assertEquals(TaskOutcome.SUCCESS, result.task(":updateModuleDeps")?.outcome)
        assertEquals(TaskOutcome.SUCCESS, result.task(":checkModuleDeps")?.outcome)

        val records = readProbeRecords(probeDir)
        assertEquals(2, records.size)
        for (record in records) {
            assertEquals("from-extension-extract", record.getProperty("env.MPS_TEST_ENV"))
            assertEquals("true", record.getProperty("env.PATH_PRESENT"))
        }
        assertEquals(setOf("false", "true"), records.map { it.getProperty("checkOnly") }.toSet())
    }

    @Test
    fun `empty mps environment still inherits host process environment in make and extract workers`() {
        val probeDir = projectDir.resolve("probe")
        projectDir.resolve(".mps").mkdirs()
        val modules = TestModules(projectDir)
        val solution = modules.solution("s1")
        val buildSol = modules.buildSolution(buildProjects = mapOf("main" to listOf(solution)))
        val buildSolPath = buildSol.relativeTo(projectDir).invariantSeparatorsPath

        projectDir.resolve("settings.gradle.kts").writeText("""rootProject.name = "env-default-inherit"""")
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

                    builds {
                        create<MainBuild>("main") {
                            buildSolutionDescriptor = file("$buildSolPath")
                            antBuildScript = file("main.xml")
                            artifactsDirectory = layout.buildDirectory.dir("artifacts/main")
                        }
                    }

                    makeModulesSeparately()
                }
                """
                    .trimIndent()
            )

        val result = runner(projectDir, ":make_s1", ":updateModuleDeps").build()
        assertEquals(TaskOutcome.SUCCESS, result.task(":make_s1")?.outcome)
        assertEquals(TaskOutcome.SUCCESS, result.task(":updateModuleDeps")?.outcome)

        val records = readProbeRecords(probeDir)
        assertEquals(2, records.size)
        for (record in records) {
            assertEquals("true", record.getProperty("env.PATH_PRESENT"))
        }
    }

    @Test
    fun `mps environment does not leak across subprojects via Gradle worker daemon reuse`() {
        val probeDir = projectDir.resolve("probe")
        val sharedDepsDir = projectDir.resolve("shared-deps").apply { mkdirs() }
        val sharedWorkerDir = projectDir.resolve("shared-worker")
        projectDir.resolve("settings.gradle.kts").writeText("""include("a", "b")""")

        for ((name, solName, envLine) in
            listOf(
                Triple("a", "solA", """environment.put("MPS_TEST_ENV", "only-in-a")"""),
                Triple("b", "solB", ""),
            )) {
            val subDir = projectDir.resolve(name).apply { mkdirs() }
            val modules = TestModules(subDir)
            val sol = modules.solution(solName)
            val buildSol = modules.buildSolution(name, buildProjects = mapOf("main" to listOf(sol)))
            val buildSolPath = buildSol.relativeTo(subDir).invariantSeparatorsPath
            subDir
                .resolve("build.gradle.kts")
                .writeText(
                    """
                    import com.specificlanguages.mps.MainBuild
                    import com.specificlanguages.mps.MakeTask

                    plugins {
                        `java-base`
                        id("com.specificlanguages.mps")
                    }

                    dependencies {
                        mpsMakeWorker(files("${FakeMps.probeWorkerJar.invariantSeparatorsPath}"))
                    }

                    mps {
                        mpsHome = file("${FakeMps.home.invariantSeparatorsPath}")
                        javaLauncher = javaToolchains.launcherFor { }
                        externalLibraryDirectories.setFrom(file("${sharedDepsDir.invariantSeparatorsPath}"))
                        pathVariables.put("probe.dir", file("${probeDir.invariantSeparatorsPath}"))
                        $envLine

                        builds {
                            create<MainBuild>("main") {
                                buildSolutionDescriptor = file("$buildSolPath")
                                antBuildScript = file("main.xml")
                                artifactsDirectory = layout.buildDirectory.dir("artifacts/main")
                            }
                        }

                        makeModulesSeparately()
                    }

                    tasks.withType<MakeTask>().configureEach {
                        workerDirectory = file("${sharedWorkerDir.invariantSeparatorsPath}")
                    }
                    """
                        .trimIndent()
                )
        }

        val result = runner(projectDir, ":a:make_solA", ":b:make_solB", "--max-workers=1").build()
        assertEquals(TaskOutcome.SUCCESS, result.task(":a:make_solA")?.outcome)
        assertEquals(TaskOutcome.SUCCESS, result.task(":b:make_solB")?.outcome)

        val records = readProbeRecords(probeDir)
        val recordA = records.single { it.getProperty("moduleIds") == "solA" }
        val recordB = records.single { it.getProperty("moduleIds") == "solB" }
        assertEquals("only-in-a", recordA.getProperty("env.MPS_TEST_ENV"))
        assertEquals(null, recordB.getProperty("env.MPS_TEST_ENV"))
    }

    @Test
    fun `plugin-managed task types are interfaces extending Task and cannot be registered standalone`() {
        val taskInterfaces =
            listOf(
                MakeTask::class.java,
                MakeBuildSolutions::class.java,
                MakeModuleCycle::class.java,
                ExtractModuleDeps::class.java,
            )
        val project = ProjectBuilder.builder().withProjectDir(projectDir).build()
        for (type in taskInterfaces) {
            assertTrue(type.isInterface, "${type.simpleName} should be an interface")
            assertTrue(Task::class.java.isAssignableFrom(type), "${type.simpleName} should extend Task")
            assertThrows<Exception>("Should refuse standalone registration of ${type.simpleName}") {
                project.tasks.register("standalone_${type.simpleName}", type).get()
            }
        }
    }
}
