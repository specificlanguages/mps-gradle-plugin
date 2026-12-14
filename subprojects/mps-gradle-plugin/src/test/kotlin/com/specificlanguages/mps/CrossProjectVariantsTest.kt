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

    private fun runner(vararg arguments: String): GradleRunner =
        GradleRunner.create().withProjectDir(projectDir).withPluginClasspath().withArguments(*arguments)
}
