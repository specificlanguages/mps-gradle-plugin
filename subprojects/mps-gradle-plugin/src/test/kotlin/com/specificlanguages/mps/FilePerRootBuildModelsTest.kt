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
    fun `derives MPS builds from file-per-root build models and invalidates Configuration Cache on header or root changes`(
        @TempDir projectDir: File
    ) {
        projectDir.resolve(".mps").mkdirs()
        val buildSol = projectDir.resolve("solutions/build/build.msd")
        writeSolutionDescriptor(buildSol, "build")
        val modelDir = buildSol.parentFile.resolve("models/build").apply { mkdirs() }
        val modelId = "r:77770000-0000-0000-0000-000000000001"
        filePerRootBuildModelXml(
                modelName = "build",
                modelId = modelId,
                mpsBuildProjects =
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
                    ),
            )
            .forEach { (name, content) -> modelDir.resolve(name).writeText(content) }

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
                dependencies { mpsMakeWorker(files()) }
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

        modelDir.resolve(".model").appendText("\n")
        val afterHeaderEdit = runner(projectDir, *args).build()
        assertThat(afterHeaderEdit.output, containsString(".model' has changed"))
        assertThat(afterHeaderEdit.output, not(containsString("Reusing configuration cache.")))

        modelDir.resolve("main.build.mpsr").appendText("\n")
        val afterRootEdit = runner(projectDir, *args).build()
        assertThat(afterRootEdit.output, containsString("main.build.mpsr' has changed"))
        assertThat(afterRootEdit.output, not(containsString("Reusing configuration cache.")))

        val extraRoot = modelDir.resolve("extra.mpsr")
        extraRoot.writeText(
            filePerRootBuildModelXml(
                    modelName = "build",
                    modelId = modelId,
                    mpsBuildProjects = listOf(BuildModelXml.MpsBuildProject(id = "pExtra", name = "extra")),
                )
                .getValue("extra.mpsr")
        )
        val afterRootAdded = runner(projectDir, *args).build()
        assertThat(afterRootAdded.output, not(containsString("Reusing configuration cache.")))
        assertThat(afterRootAdded.output.lines(), hasItem(":generateExtra SKIPPED"))

        extraRoot.delete()
        val afterRootDeleted = runner(projectDir, *args).build()
        assertThat(afterRootDeleted.output, not(containsString("Reusing configuration cache.")))
        assertThat(afterRootDeleted.output.lines(), not(hasItem(":generateExtra SKIPPED")))
    }

    @Test
    fun `non-opted-in Gradle project with file-per-root build model builds and resolves from downstream Gradle project`(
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

                mps.mpsHome = layout.projectDirectory.dir("fake-mps")

                dependencies {
                    api(project(":b"))
                }

                mps.builds {
                    create<MainBuild>("main") {
                        buildSolutionDescriptor = file("a.msd")
                        artifactsDirectory = layout.buildDirectory.dir("artifacts/main")
                    }
                }

                tasks.register("resolveExported") {
                    val exported = configurations["exportedMpsLibraries"].incoming.files
                    val buildSolutions =
                        configurations["mpsLibraries"].incoming.artifactView {
                            componentFilter { it is ProjectComponentIdentifier }
                            attributes.attribute(
                                Attribute.of("com.specificlanguages.mps.contents", String::class.java),
                                "build-solutions",
                            )
                        }.files
                    val root = rootDir
                    doLast {
                        println("exported=" + exported.files.map { it.name }.sorted())
                        println(
                            "buildSolutions=" +
                                buildSolutions.files.map { it.relativeTo(root).invariantSeparatorsPath }.sorted()
                        )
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

        val resolved = runner(projectDir, ":a:resolveExported", "-x", ":b:zip").build().output.lines()
        assertThat(resolved, hasItem(containsString("exported=")))
        assertThat(resolved, hasItem("buildSolutions=[b/b.msd, b/models]"))
    }

    private fun runner(projectDir: File, vararg arguments: String): GradleRunner =
        GradleRunner.create().withProjectDir(projectDir).withPluginClasspath().withArguments(*arguments)
}
