package com.specificlanguages.mps

import com.specificlanguages.mps.scenario.BuildModelXml
import com.specificlanguages.mps.scenario.filePerRootBuildModelXml
import java.io.File
import org.gradle.testkit.runner.GradleRunner
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.hasItem
import org.hamcrest.Matchers.hasItems
import org.hamcrest.Matchers.not
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class FilePerRootBuildModelsTest {

    @Test
    fun `derives MPS builds from file-per-root build solution deps and invalidates Configuration Cache on deps changes`(
        @TempDir projectDir: File
    ) {
        projectDir.resolve(".mps").mkdirs()
        val buildSol = projectDir.resolve("solutions/build/build.msd")
        writeSolutionDescriptor(buildSol, "build")
        val modelDir = buildSol.parentFile.resolve("models/build").apply { mkdirs() }
        val modelId = "r:77770000-0000-0000-0000-000000000001"
        val initialProjects =
            listOf(
                BuildModelXml.MpsBuildProject(
                    id = "pMain",
                    name = "main.build",
                    antBuildScript = "main.xml",
                ),
                BuildModelXml.MpsBuildProject(
                    id = "pTests",
                    name = "tests.build",
                    antBuildScript = "tests.xml",
                    moduleTestsPlugin = true,
                    dependencies = listOf(BuildModelXml.Dependency.SameModel("pMain")),
                ),
            )
        writeSolutionDeps(buildSol, "build", modelId = modelId, projects = initialProjects)
        filePerRootBuildModelXml(modelName = "build", modelId = modelId, mpsBuildProjects = initialProjects).forEach {
            (name, content) ->
            modelDir.resolve(name).writeText(content)
        }

        projectDir.resolve("settings.gradle.kts").writeText("""rootProject.name = "fpr-cc-test"""")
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
                    mpsMakeWorker(files())
                    executeGenerators(files())
                }
                mps {
                    mpsHome = layout.projectDirectory.dir("fake-mps")
                    javaLauncher = javaToolchains.launcherFor { }
                    buildsFromBuildSolutions("solutions/build/build.msd")
                }
                tasks.register("inspect") {
                    val info = provider {
                        mps.builds.sortedBy { it.name }.map { b ->
                            val kind = if (b is MainBuild) "MainBuild" else "TestBuild"
                            "${'$'}{b.name}:${'$'}kind:${'$'}{b.antBuildScript.get().asFile.name}:${'$'}{b.dependencies.get().map { it.name }}"
                        }
                    }
                    doLast { info.get().forEach(::println) }
                }
                """
                    .trimIndent()
            )

        val inspectResult = runner(projectDir, "inspect", "--warning-mode=fail").build()
        assertThat(
            inspectResult.output.lines(),
            hasItems("main.build:MainBuild:main.xml:[]", "tests.build:TestBuild:tests.xml:[main.build]"),
        )

        val args =
            arrayOf("generate", "--dry-run", "--configuration-cache", "-Dorg.gradle.unsafe.isolated-projects=true")
        runner(projectDir, *args).build()
        assertThat(runner(projectDir, *args).build().output, containsString("Reusing configuration cache."))

        // Editing raw .model / .mpsr files does not invalidate CC; updating build.msd.deps.json does.
        modelDir.resolve(".model").appendText("\n")
        assertThat(runner(projectDir, *args).build().output, containsString("Reusing configuration cache."))

        val extraProject = BuildModelXml.MpsBuildProject(id = "pExtra", name = "extra")
        writeSolutionDeps(buildSol, "build", modelId = modelId, projects = initialProjects + extraProject)
        val afterProjectAdded = runner(projectDir, *args).build()
        assertThat(afterProjectAdded.output, containsString("build.msd.deps.json' has changed"))
        assertThat(afterProjectAdded.output, not(containsString("Reusing configuration cache.")))
        assertThat(afterProjectAdded.output.lines(), hasItem(":generateExtra SKIPPED"))

        writeSolutionDeps(buildSol, "build", modelId = modelId, projects = initialProjects)
        val afterProjectRemoved = runner(projectDir, *args).build()
        assertThat(afterProjectRemoved.output, not(containsString("Reusing configuration cache.")))
        assertThat(afterProjectRemoved.output.lines(), not(hasItem(":generateExtra SKIPPED")))
    }

    @Test
    fun `non-opted-in Gradle project with file-per-root build model builds without deps files`(
        @TempDir projectDir: File
    ) {
        projectDir.resolve("settings.gradle.kts").writeText("""include("a", "b")""")
        val bDir = projectDir.resolve("b").apply { mkdirs() }
        val bSolution = bDir.resolve("b.msd")
        writeSolutionDescriptor(bSolution, "b")
        val modelDir = bDir.resolve("models/build").apply { mkdirs() }
        filePerRootBuildModelXml(
                modelName = "build",
                mpsBuildProjects =
                    listOf(
                        BuildModelXml.MpsBuildProject(
                            name = "bLibs",
                            baseDirectory = ".",
                            antBuildScript = "bLibs.xml",
                        )
                    ),
            )
            .forEach { (name, content) -> modelDir.resolve(name).writeText(content) }
        bDir
            .resolve("build.gradle.kts")
            .writeText(
                """
                import com.specificlanguages.mps.MainBuild

                plugins { id("com.specificlanguages.mps") }

                dependencies { executeGenerators(files()) }
                mps.mpsHome = layout.projectDirectory.dir("fake-mps")

                mps.builds {
                    create<MainBuild>("bLibs") {
                        buildSolutionDescriptor = file("b.msd")
                        antBuildScript = layout.projectDirectory.file("bLibs.xml")
                        artifactsDirectory = layout.buildDirectory.dir("artifacts/bLibs")
                    }
                }
                """
                    .trimIndent()
            )

        val aDir = projectDir.resolve("a").apply { mkdirs() }
        aDir
            .resolve("build.gradle.kts")
            .writeText(
                """
                import com.specificlanguages.mps.MainBuild

                plugins { id("com.specificlanguages.mps") }

                dependencies {
                    api(project(":b"))
                    executeGenerators(files())
                }
                mps.mpsHome = layout.projectDirectory.dir("fake-mps")

                mps.builds {
                    create<MainBuild>("main") {
                        buildSolutionDescriptor = file("a.msd")
                        artifactsDirectory = layout.buildDirectory.dir("artifacts/main")
                    }
                }
                """
                    .trimIndent()
            )

        val assembleDryRun = runner(projectDir, ":b:assemble", "--dry-run").build().output.lines()
        assertThat(assembleDryRun, hasItem(":b:generateBuildScripts SKIPPED"))

        val consumerBuildScriptsDryRun =
            runner(projectDir, ":a:generateBuildScripts", "--dry-run").build().output.lines()
        assertThat(consumerBuildScriptsDryRun, hasItem(":a:generateBuildScripts SKIPPED"))
    }

    private fun runner(projectDir: File, vararg arguments: String): GradleRunner =
        GradleRunner.create().withProjectDir(projectDir).withPluginClasspath().withArguments(*arguments)
}
