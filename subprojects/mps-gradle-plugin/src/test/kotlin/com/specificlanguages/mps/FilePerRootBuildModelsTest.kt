package com.specificlanguages.mps

import com.specificlanguages.mps.scenario.BuildModelXml
import com.specificlanguages.mps.scenario.filePerRootBuildModelXml
import java.io.File
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.hasItem
import org.hamcrest.Matchers.hasItems
import org.hamcrest.Matchers.not
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class FilePerRootBuildModelsTest {

    @Test
    fun `derives MPS builds from file-per-root build models without deps files and invalidates Configuration Cache on edits`(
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
                dependencies { executeGenerators(files()) }
                mps {
                    mpsHome = layout.projectDirectory.dir("fake-mps")
                    javaLauncher = javaToolchains.launcherFor { }
                    buildsFromBuildSolutions("solutions/build/build.msd")
                    builds {
                        named<MainBuild>("main.build") { published = false }
                    }
                }
                tasks.register("inspect") {
                    val info = provider {
                        mps.builds.sortedBy { it.name }.map { b ->
                            val kind = if (b is MainBuild) "MainBuild" else "TestBuild"
                            val pub = (b as? MainBuild)?.published?.orNull
                            "${'$'}{b.name}:${'$'}kind:${'$'}pub:${'$'}{b.antBuildScript.get().asFile.name}:${'$'}{b.dependencies.get().map { it.name }}"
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
            hasItems("main.build:MainBuild:false:main.xml:[]", "tests.build:TestBuild:null:tests.xml:[main.build]"),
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
}
