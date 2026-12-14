package com.specificlanguages.mps

import com.specificlanguages.mps.internal.make.TestModules
import com.specificlanguages.mps.scenario.FakeMps
import java.io.File
import org.gradle.testkit.runner.GradleRunner
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.hasItem
import org.hamcrest.Matchers.not
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class CrossProjectVariantsTest {
    @TempDir lateinit var projectDir: File

    @Test
    fun `opted-in make tasks consume opted-in project modules via views and non-opted-in via artifactRoots`() {
        projectDir.resolve("settings.gradle.kts").writeText("""include("a", "b", "c")""")

        val bModules = TestModules(projectDir.resolve("b"))
        val lib = bModules.solution("lib")
        val unused = bModules.solution("unused")
        val bBuild = bModules.buildSolution("b", buildProjects = mapOf("bLibs" to listOf(lib, unused)))
        projectDir
            .resolve("b/build.gradle.kts")
            .writeText(
                """
                import com.specificlanguages.mps.MainBuild

                plugins {
                    id("com.specificlanguages.mps")
                }

                mpsDefaults.mpsHome = layout.projectDirectory.dir("fake-mps")

                mpsBuilds {
                    create<MainBuild>("bLibs") {
                        buildSolutionDescriptor = file("${bBuild.relativeTo(projectDir.resolve("b")).invariantSeparatorsPath}")
                        buildFile = file("bLibs.xml")
                        buildArtifactsDirectory = layout.buildDirectory.dir("artifacts/bLibs")
                    }
                }

                mpsDefaults.makeModulesSeparately()
                """
                    .trimIndent()
            )

        projectDir.resolve("c").mkdirs()
        projectDir.resolve("c/c.msd").writeText("""<solution name="c" uuid="c0000000-0000-0000-0000-000000000000" />""")
        projectDir
            .resolve("c/build.gradle.kts")
            .writeText(
                """
                import com.specificlanguages.mps.MainBuild

                plugins {
                    id("com.specificlanguages.mps")
                }

                mpsDefaults.mpsHome = layout.projectDirectory.dir("fake-mps")

                mpsBuilds {
                    create<MainBuild>("cLibs") {
                        buildSolutionDescriptor = file("c.msd")
                        buildArtifactsDirectory = layout.buildDirectory.dir("artifacts/cLibs")
                    }
                }
                """
                    .trimIndent()
            )

        val aModules = TestModules(projectDir.resolve("a"))
        val app = aModules.solution("app", dependencies = listOf("lib", "legacy-ext"))
        val aBuild = aModules.buildSolution("a", buildProjects = mapOf("main" to listOf(app)))
        projectDir
            .resolve("a/build.gradle.kts")
            .writeText(
                """
                import com.specificlanguages.mps.MakeModuleCycle
                import com.specificlanguages.mps.MainBuild

                plugins {
                    id("com.specificlanguages.mps")
                }

                mpsDefaults.mpsHome = layout.projectDirectory.dir("fake-mps")

                dependencies {
                    api(project(":b"))
                    api(project(":c"))
                }

                mpsBuilds {
                    create<MainBuild>("main") {
                        buildSolutionDescriptor = file("${aBuild.relativeTo(projectDir.resolve("a")).invariantSeparatorsPath}")
                        buildFile = file("main.xml")
                        buildArtifactsDirectory = layout.buildDirectory.dir("artifacts/main")
                    }
                }

                mpsDefaults.makeModulesSeparately()

                tasks.register("printMakeInputs") {
                    val makeApp = tasks.named<MakeModuleCycle>("make_app")
                    val root = rootDir
                    doLast {
                        val task = makeApp.get()
                        println("modulesToLoad=" + task.modulesToLoad.files.map { it.relativeTo(root).invariantSeparatorsPath }.sorted())
                        println("dependencyOutputs=" + task.dependencyOutputs.files.map { it.relativeTo(root).invariantSeparatorsPath }.sorted())
                        println("artifactRoots=" + task.artifactRoots.files.map { it.relativeTo(root).invariantSeparatorsPath }.sorted())
                    }
                }
                """
                    .trimIndent()
            )

        val dryRunLines = runner(":a:make_app", "--dry-run").build().output.lines()
        assertThat(dryRunLines, hasItem(":b:make_lib SKIPPED"))
        assertThat(dryRunLines, hasItem(":c:assembleCLibs SKIPPED"))
        assertThat(dryRunLines, not(hasItem(":b:assembleBLibs SKIPPED")))
        assertThat(dryRunLines, not(hasItem(":b:make_unused SKIPPED")))

        val buildScriptsDryRun = runner(":a:generateBuildScripts", "--dry-run").build().output.lines()
        assertThat(buildScriptsDryRun, not(hasItem(":b:make_lib SKIPPED")))
        assertThat(buildScriptsDryRun, not(hasItem(":c:assembleCLibs SKIPPED")))

        val inputsLines =
            runner(":a:printMakeInputs", "-x", ":b:make_lib", "-x", ":c:assembleCLibs", "-x", ":a:make_app")
                .build()
                .output
                .lines()
        assertThat(inputsLines, hasItem("modulesToLoad=[a/app/app.msd, b/lib/lib.msd]"))
        assertThat(
            inputsLines,
            hasItem("dependencyOutputs=[b/lib/classes_gen, b/lib/models, b/lib/source_gen, b/lib/source_gen.caches]"),
        )
        assertThat(inputsLines, hasItem("artifactRoots=[a/build/dependencies, c/build/artifacts/cLibs]"))
    }

    @Test
    fun `make task fails at execution time when a required external module is not loaded`() {
        val modules = TestModules(projectDir)
        val a = modules.solution("a", dependencies = listOf("missing-ext-id"))
        val buildSol = modules.buildSolution(buildProjects = mapOf("main" to listOf(a)))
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
                    mpsMakeWorker(files("${FakeMps.workerJar.invariantSeparatorsPath}"))
                }

                mpsDefaults {
                    mpsHome = file("${FakeMps.home.invariantSeparatorsPath}")
                    javaLauncher = javaToolchains.launcherFor { }
                }

                mpsBuilds {
                    create<MainBuild>("main") {
                        buildSolutionDescriptor = file("${buildSol.relativeTo(projectDir).invariantSeparatorsPath}")
                        buildFile = file("main.xml")
                        buildArtifactsDirectory = layout.buildDirectory.dir("artifacts/main")
                    }
                }

                mpsDefaults.makeModulesSeparately()
                """
                    .trimIndent()
            )

        val result = runner(":make_a").buildAndFail()
        assertThat(result.output, containsString("missing-ext-id"))
    }

    @Test
    fun `testImplementation project dependencies are not forwarded through apiElements per-module variants`() {
        projectDir.resolve("settings.gradle.kts").writeText("""include("base", "helper", "mid", "app")""")

        val baseModules = TestModules(projectDir.resolve("base"))
        val baseLib = baseModules.solution("base-lib")
        val baseBuild = baseModules.buildSolution("base", buildProjects = mapOf("baseLibs" to listOf(baseLib)))
        projectDir
            .resolve("base/build.gradle.kts")
            .writeText(
                optedInBuildScript(
                    baseBuild.relativeTo(projectDir.resolve("base")).invariantSeparatorsPath,
                    "baseLibs",
                )
            )

        val helperModules = TestModules(projectDir.resolve("helper"))
        val helperLib = helperModules.solution("helper-lib")
        val helperBuild =
            helperModules.buildSolution("helper", buildProjects = mapOf("helperLibs" to listOf(helperLib)))
        projectDir
            .resolve("helper/build.gradle.kts")
            .writeText(
                optedInBuildScript(
                    helperBuild.relativeTo(projectDir.resolve("helper")).invariantSeparatorsPath,
                    "helperLibs",
                )
            )

        val midModules = TestModules(projectDir.resolve("mid"))
        val m = midModules.solution("m", dependencies = listOf("base-lib", "helper-lib"))
        val midBuild = midModules.buildSolution("mid", buildProjects = mapOf("midLibs" to listOf(m)))
        projectDir
            .resolve("mid/build.gradle.kts")
            .writeText(
                optedInBuildScript(
                    midBuild.relativeTo(projectDir.resolve("mid")).invariantSeparatorsPath,
                    "midLibs",
                    dependencies =
                        """
                        api(project(":base"))
                        testImplementation(project(":helper"))
                        """
                            .trimIndent(),
                )
            )

        val appModules = TestModules(projectDir.resolve("app"))
        val a = appModules.solution("a", dependencies = listOf("m"))
        val appBuild = appModules.buildSolution("app", buildProjects = mapOf("main" to listOf(a)))
        projectDir
            .resolve("app/build.gradle.kts")
            .writeText(
                optedInBuildScript(
                    appBuild.relativeTo(projectDir.resolve("app")).invariantSeparatorsPath,
                    "main",
                    dependencies = """api(project(":mid"))""",
                    extraTasks =
                        """
                        tasks.register("printMakeInputs") {
                            val makeA = tasks.named<com.specificlanguages.mps.MakeModuleCycle>("make_a")
                            val root = rootDir
                            doLast {
                                val task = makeA.get()
                                println("modulesToLoad=" + task.modulesToLoad.files.map { it.relativeTo(root).invariantSeparatorsPath }.sorted())
                                println("dependencyOutputs=" + task.dependencyOutputs.files.map { it.relativeTo(root).invariantSeparatorsPath }.sorted())
                            }
                        }
                        """,
                )
            )

        val inputsLines =
            runner(
                    ":app:printMakeInputs",
                    "-x",
                    ":base:make_base-lib",
                    "-x",
                    ":helper:make_helper-lib",
                    "-x",
                    ":mid:make_m",
                )
                .build()
                .output
                .lines()
        assertThat(inputsLines, hasItem("modulesToLoad=[app/a/a.msd, base/base-lib/base-lib.msd, mid/m/m.msd]"))
        assertThat(inputsLines, not(hasItem(containsString("helper-lib"))))
    }

    @Test
    fun `variants forward project dependencies inherited via extendsFrom`() {
        projectDir.resolve("settings.gradle.kts").writeText("""include("base", "mid", "app")""")

        val baseModules = TestModules(projectDir.resolve("base"))
        val b = baseModules.solution("b")
        val baseBuild = baseModules.buildSolution("base", buildProjects = mapOf("baseLibs" to listOf(b)))
        projectDir
            .resolve("base/build.gradle.kts")
            .writeText(
                optedInBuildScript(
                    baseBuild.relativeTo(projectDir.resolve("base")).invariantSeparatorsPath,
                    "baseLibs",
                )
            )

        val midModules = TestModules(projectDir.resolve("mid"))
        val m = midModules.solution("m", dependencies = listOf("b"))
        val midBuild = midModules.buildSolution("mid", buildProjects = mapOf("midLibs" to listOf(m)))
        projectDir
            .resolve("mid/build.gradle.kts")
            .writeText(
                optedInBuildScript(
                    midBuild.relativeTo(projectDir.resolve("mid")).invariantSeparatorsPath,
                    "midLibs",
                    dependencies = """"customApi"(project(":base"))""",
                    preDependencies =
                        """
                        val customApi = configurations.create("customApi")
                        configurations.named("api") { extendsFrom(customApi) }
                        """
                            .trimIndent(),
                )
            )

        val appModules = TestModules(projectDir.resolve("app"))
        val a = appModules.solution("a", dependencies = listOf("m"))
        val appBuild = appModules.buildSolution("app", buildProjects = mapOf("main" to listOf(a)))
        projectDir
            .resolve("app/build.gradle.kts")
            .writeText(
                optedInBuildScript(
                    appBuild.relativeTo(projectDir.resolve("app")).invariantSeparatorsPath,
                    "main",
                    dependencies = """api(project(":mid"))""",
                    extraTasks =
                        """
                        tasks.register("printMakeInputs") {
                            val makeA = tasks.named<com.specificlanguages.mps.MakeModuleCycle>("make_a")
                            val root = rootDir
                            doLast {
                                println("modulesToLoad=" + makeA.get().modulesToLoad.files.map { it.relativeTo(root).invariantSeparatorsPath }.sorted())
                            }
                        }
                        """,
                )
            )

        val inputsLines =
            runner(":app:printMakeInputs", "-x", ":base:make_b", "-x", ":mid:make_m").build().output.lines()
        assertThat(inputsLines, hasItem("modulesToLoad=[app/a/a.msd, base/b/b.msd, mid/m/m.msd]"))
    }

    @Test
    fun `cross-project artifact views resolve foreign module IDs`() {
        projectDir.resolve("settings.gradle.kts").writeText("""include("lib", "app")""")

        val libModules = TestModules(projectDir.resolve("lib"))
        val foreignId = "~foo.bar:baz/qux"
        val foreign = libModules.solution("foreign", id = foreignId)
        val libBuild = libModules.buildSolution("lib", buildProjects = mapOf("lib" to listOf(foreign)))
        projectDir
            .resolve("lib/build.gradle.kts")
            .writeText(
                optedInBuildScript(
                    libBuild.relativeTo(projectDir.resolve("lib")).invariantSeparatorsPath,
                    "lib",
                    useFakeWorker = true,
                )
            )

        val appModules = TestModules(projectDir.resolve("app"))
        val app = appModules.solution("app", dependencies = listOf(foreignId))
        val appBuild = appModules.buildSolution(buildProjects = mapOf("main" to listOf(app)))
        projectDir
            .resolve("app/build.gradle.kts")
            .writeText(
                optedInBuildScript(
                    appBuild.relativeTo(projectDir.resolve("app")).invariantSeparatorsPath,
                    "main",
                    dependencies = """api(project(":lib"))""",
                    useFakeWorker = true,
                    extraTasks =
                        """
                        tasks.register("printMakeInputs") {
                            val makeApp = tasks.named<com.specificlanguages.mps.MakeModuleCycle>("make_app")
                            val root = rootDir
                            doLast {
                                println("modulesToLoad=" + makeApp.get().modulesToLoad.files.map { it.relativeTo(root).invariantSeparatorsPath }.sorted())
                            }
                        }
                        """,
                )
            )

        val dryRunLines = runner(":app:make_app", "--dry-run").build().output.lines()
        assertThat(dryRunLines, hasItem(":lib:make_foreign SKIPPED"))

        val inputsLines = runner(":app:printMakeInputs", "-x", ":lib:make_foreign").build().output.lines()
        assertThat(inputsLines, hasItem("modulesToLoad=[app/app/app.msd, lib/foreign/foreign.msd]"))

        runner(":app:make_app").build()
        assertThat(projectDir.resolve("app/app/classes_gen/Generated.class").isFile, org.hamcrest.Matchers.`is`(true))
    }

    @Test
    fun `3-project mixed chain resolves non-opted-in api base behind opted-in mid`() {
        projectDir.resolve("settings.gradle.kts").writeText("""include("legacyBase", "mid", "app")""")

        projectDir.resolve("legacyBase").mkdirs()
        projectDir
            .resolve("legacyBase/legacyBase.msd")
            .writeText("""<solution name="legacyBase" uuid="legacy-base-0000" />""")
        projectDir.resolve("legacyBase/legacyLibs.xml").writeText("<project/>")
        projectDir
            .resolve("legacyBase/build.gradle.kts")
            .writeText(
                """
                import com.specificlanguages.mps.MainBuild

                plugins {
                    `java-base`
                    id("com.specificlanguages.mps")
                }
                dependencies {
                    mpsMakeWorker(files("${FakeMps.workerJar.invariantSeparatorsPath}"))
                }
                mpsDefaults {
                    mpsHome = file("${FakeMps.home.invariantSeparatorsPath}")
                    javaLauncher = javaToolchains.launcherFor { }
                }
                mpsBuilds {
                    create<MainBuild>("legacyLibs") {
                        buildSolutionDescriptor = file("legacyBase.msd")
                        buildFile = file("legacyLibs.xml")
                        buildArtifactsDirectory = layout.buildDirectory.dir("artifacts/legacyLibs")
                    }
                }
                tasks.named("antGenerateLegacyLibs") { setActions(emptyList()) }
                tasks.named("assembleLegacyLibs") {
                    val out = layout.buildDirectory.dir("artifacts/legacyLibs")
                    outputs.dir(out)
                    setActions(listOf(Action<Task> {
                        val dir = out.get().asFile
                        dir.mkdirs()
                        dir.resolve("base-lib.msd").writeText("<solution uuid=\"base-lib\"/>")
                    }))
                }
                """
                    .trimIndent()
            )

        val midModules = TestModules(projectDir.resolve("mid"))
        val m = midModules.solution("m", dependencies = listOf("base-lib"))
        val midBuild = midModules.buildSolution("mid", buildProjects = mapOf("midLibs" to listOf(m)))
        projectDir
            .resolve("mid/build.gradle.kts")
            .writeText(
                optedInBuildScript(
                    midBuild.relativeTo(projectDir.resolve("mid")).invariantSeparatorsPath,
                    "midLibs",
                    dependencies = """api(project(":legacyBase"))""",
                    useFakeWorker = true,
                )
            )

        val appModules = TestModules(projectDir.resolve("app"))
        val a = appModules.solution("a", dependencies = listOf("m"))
        val appBuild = appModules.buildSolution("app", buildProjects = mapOf("main" to listOf(a)))
        projectDir
            .resolve("app/build.gradle.kts")
            .writeText(
                optedInBuildScript(
                    appBuild.relativeTo(projectDir.resolve("app")).invariantSeparatorsPath,
                    "main",
                    dependencies = """api(project(":mid"))""",
                    useFakeWorker = true,
                    extraTasks =
                        """
                        tasks.register("printArtifactRoots") {
                            val makeA = tasks.named<com.specificlanguages.mps.MakeModuleCycle>("make_a")
                            val root = rootDir
                            doLast {
                                println("artifactRoots=" + makeA.get().artifactRoots.files.map { it.relativeTo(root).invariantSeparatorsPath }.sorted())
                            }
                        }
                        """,
                )
            )

        val dryRunLines = runner(":app:make_a", "--dry-run").build().output.lines()
        assertThat(dryRunLines, hasItem(":mid:make_m SKIPPED"))
        assertThat(dryRunLines, hasItem(":legacyBase:assembleLegacyLibs SKIPPED"))
        assertThat(dryRunLines, not(hasItem(":mid:assembleMidLibs SKIPPED")))

        val rootsLines =
            runner(":app:printArtifactRoots", "-x", ":legacyBase:assembleLegacyLibs", "-x", ":mid:make_m")
                .build()
                .output
                .lines()
        assertThat(
            rootsLines,
            hasItem("artifactRoots=[app/build/dependencies, legacyBase/build/artifacts/legacyLibs]"),
        )

        runner(":app:make_a").build()
        assertThat(projectDir.resolve("app/a/classes_gen/Generated.class").isFile, org.hamcrest.Matchers.`is`(true))
    }

    private fun optedInBuildScript(
        buildSolutionPath: String,
        buildName: String,
        dependencies: String = "",
        extraTasks: String = "",
        useFakeWorker: Boolean = false,
        preDependencies: String = "",
    ): String {
        val workerDependency =
            if (useFakeWorker) """mpsMakeWorker(files("${FakeMps.workerJar.invariantSeparatorsPath}"))""" else ""
        val combinedDependencies = listOfNotNull(workerDependency.ifEmpty { null }, dependencies.ifEmpty { null })
        val mpsDefaultsBlock =
            if (useFakeWorker) {
                """
                mpsDefaults {
                    mpsHome = file("${FakeMps.home.invariantSeparatorsPath}")
                    javaLauncher = javaToolchains.launcherFor { }
                }
                """
                    .trimIndent()
            } else {
                """mpsDefaults.mpsHome = layout.projectDirectory.dir("fake-mps")"""
            }
        return """
        import com.specificlanguages.mps.MainBuild

        plugins {
            ${if (useFakeWorker) "`java-base`" else ""}
            id("com.specificlanguages.mps")
        }

        $mpsDefaultsBlock

        $preDependencies
        ${if (combinedDependencies.isEmpty()) "" else "dependencies {\n    ${combinedDependencies.joinToString("\n    ")}\n}"}

        mpsBuilds {
            create<MainBuild>("$buildName") {
                buildSolutionDescriptor = file("$buildSolutionPath")
                buildFile = file("$buildName.xml")
                buildArtifactsDirectory = layout.buildDirectory.dir("artifacts/$buildName")
            }
        }

        mpsDefaults.makeModulesSeparately()
        $extraTasks
        """
            .trimIndent()
    }

    private fun runner(vararg arguments: String): GradleRunner =
        GradleRunner.create().withProjectDir(projectDir).withPluginClasspath().withArguments(*arguments)
}
