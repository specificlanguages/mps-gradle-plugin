package com.specificlanguages.mps

import com.specificlanguages.mps.deps.ModuleDepsFile
import com.specificlanguages.mps.internal.make.TestModules
import com.specificlanguages.mps.scenario.BuildModelXml
import com.specificlanguages.mps.scenario.buildModelXml
import java.io.File
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.hasItem
import org.hamcrest.Matchers.not
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class BuildsFromBuildSolutionsConfigurationCacheTest {

    @Test
    fun `supports Configuration Cache and Isolated Projects and invalidates on build solution edits`(
        @TempDir projectDir: File
    ) {
        val modules = TestModules(projectDir)
        val buildSol = modules.buildSolution(buildProjects = mapOf("main" to listOf(modules.solution("sol"))))
        val buildModel = buildSol.parentFile.resolve("models/build.mps")
        projectDir.resolve("settings.gradle.kts").writeText("""rootProject.name = "cc-test"""")
        val buildGradle = projectDir.resolve("build.gradle.kts")
        buildGradle.writeText(
            """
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
                buildsFromBuildSolutions("build/build.msd")
            }
            """
                .trimIndent()
        )

        val args =
            arrayOf("generate", "--dry-run", "--configuration-cache", "-Dorg.gradle.unsafe.isolated-projects=true")
        runner(projectDir, *args).build()
        assertThat(runner(projectDir, *args).build().output, containsString("Reusing configuration cache."))

        buildModel.appendText("\n")
        val afterModelEdit = runner(projectDir, *args).build()
        assertThat(afterModelEdit.output, containsString("build.mps' has changed"))
        assertThat(afterModelEdit.output, not(containsString("Reusing configuration cache.")))

        val extraModel = buildSol.parentFile.resolve("models/extra.mps")
        extraModel.writeText(
            buildModelXml(
                modelName = "extra",
                mpsBuildProjects = listOf(BuildModelXml.MpsBuildProject(name = "extra")),
                modelId = "r:ffff0000-0000-0000-0000-000000000001",
            )
        )
        val afterModelAdded = runner(projectDir, *args).build()
        assertThat(afterModelAdded.output, not(containsString("Reusing configuration cache.")))
        assertThat(afterModelAdded.output.lines(), hasItem(":generateExtra SKIPPED"))
        extraModel.delete()

        val afterModelDeleted = runner(projectDir, *args).build()
        assertThat(afterModelDeleted.output, not(containsString("Reusing configuration cache.")))
        assertThat(afterModelDeleted.output.lines(), not(hasItem(":generateExtra SKIPPED")))

        // Adding, editing, and deleting a model in nested subdirectories (e.g. com/foo/bar/example/nested.mps)
        // must also invalidate the configuration cache.
        val nestedModel = buildSol.parentFile.resolve("models/com/foo/bar/example/nested.mps")
        nestedModel.parentFile.mkdirs()
        nestedModel.writeText(
            buildModelXml(
                modelName = "com.foo.bar.example.nested",
                mpsBuildProjects = listOf(BuildModelXml.MpsBuildProject(name = "nested")),
                modelId = "r:ffff0000-0000-0000-0000-000000000002",
            )
        )
        val afterNestedAdded = runner(projectDir, *args).build()
        assertThat(afterNestedAdded.output, not(containsString("Reusing configuration cache.")))
        assertThat(afterNestedAdded.output.lines(), hasItem(":generateNested SKIPPED"))
        assertThat(runner(projectDir, *args).build().output, containsString("Reusing configuration cache."))

        nestedModel.appendText("\n")
        val afterNestedEdited = runner(projectDir, *args).build()
        assertThat(afterNestedEdited.output, containsString("nested.mps' has changed"))
        assertThat(afterNestedEdited.output, not(containsString("Reusing configuration cache.")))

        nestedModel.delete()
        val afterNestedDeleted = runner(projectDir, *args).build()
        assertThat(afterNestedDeleted.output, not(containsString("Reusing configuration cache.")))
        assertThat(afterNestedDeleted.output.lines(), not(hasItem(":generateNested SKIPPED")))

        buildSol.appendText("\n")
        val afterDescriptorEdit = runner(projectDir, *args).build()
        assertThat(afterDescriptorEdit.output, containsString("build.msd' has changed"))
        assertThat(afterDescriptorEdit.output, not(containsString("Reusing configuration cache.")))

        buildGradle.appendText("\nmps.makeModulesSeparately()\n")
        assertThat(runner(projectDir, *args).build().output.lines(), hasItem(":make_sol SKIPPED"))
        assertThat(runner(projectDir, *args).build().output, containsString("Reusing configuration cache."))

        val buildDepsFile = ModuleDepsFile.depsFileFor(buildSol.toPath()).toFile()
        buildDepsFile.appendText("\n")
        val afterDepsEdit = runner(projectDir, *args).build()
        assertThat(afterDepsEdit.output, containsString("build.msd.deps.json' has changed"))
        assertThat(afterDepsEdit.output, not(containsString("Reusing configuration cache.")))

        projectDir.resolve(".mps").mkdirs()
        val afterMpsDirAdded = runner(projectDir, *args).build()
        assertThat(afterMpsDirAdded.output, not(containsString("Reusing configuration cache.")))
    }
}
