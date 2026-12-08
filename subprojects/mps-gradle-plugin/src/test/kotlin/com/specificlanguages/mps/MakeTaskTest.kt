package com.specificlanguages.mps

import com.specificlanguages.mps.internal.make.MakeBuildSolutions
import com.specificlanguages.mps.internal.make.MakeModuleCycle
import com.specificlanguages.mps.scenario.MpsJsonFixture
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.internal.TaskInternal
import org.gradle.api.internal.project.ProjectInternal
import org.gradle.testfixtures.ProjectBuilder
import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.*
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.zip.ZipFile

class MakeTaskTest {
    companion object {
        private const val LANGUAGE_JAR = "com.specificlanguages.json.jar"
    }

    private fun mpsJsonProject(workDir: File): Project {
        MpsJsonFixture.directory.copyRecursively(workDir)
        // The project is configured below; evaluating it must not run the fixture's build script.
        workDir.resolve("build.gradle.kts").delete()
        workDir.resolve("settings.gradle.kts").delete()
        val project = ProjectBuilder.builder().withProjectDir(workDir).build()
        project.plugins.apply("com.specificlanguages.mps")
        project.extensions.getByType(MpsDefaultsExtension::class.java).mpsHome.set(workDir.resolve("fake-mps"))
        @Suppress("UNCHECKED_CAST")
        val mpsBuilds = project.extensions.getByName("mpsBuilds") as org.gradle.api.PolymorphicDomainObjectContainer<MpsBuild>
        mpsBuilds.create("main", MainBuild::class.java) {
            buildSolutionDescriptor.set(workDir.resolve("solutions/com.specificlanguages.json.build/com.specificlanguages.json.build.msd"))
            buildFile.set(workDir.resolve("build.xml"))
            buildArtifactsDirectory.set(project.layout.buildDirectory.dir("artifacts/com.specificlanguages.json"))
        }
        return project
    }

    @Test
    fun `registers one make task per module and makes generate depend on the make tasks`(@TempDir workDir: File) {
        val project = mpsJsonProject(workDir)
        project.extensions.getByType(MpsDefaultsExtension::class.java).makeModulesSeparately()
        (project as ProjectInternal).evaluate()

        val moduleCycleMakeTasks = project.tasks.matching { it.group == "mps make" }.map { it.name }.sorted()
        // The build also lists its build solution, which generateBuildScripts makes.
        assertEquals(
            listOf("make_com.specificlanguages.json", "make_com.specificlanguages.json.build.common"),
            moduleCycleMakeTasks,
        )

        assertThat(
            dependencyNames(project, "generateMain"),
            containsInAnyOrder(*(moduleCycleMakeTasks + "generateBuildScripts").toTypedArray()),
        )
    }

    @Test
    fun `registers no make tasks of modules if the project doesn't opt in`(@TempDir workDir: File) {
        val project = mpsJsonProject(workDir)
        (project as ProjectInternal).evaluate()

        assertEquals(emptyList<String>(), project.tasks.matching { it.group == "mps make" }.map { it.name })
        assertThat(dependencyNames(project, "generateMain"), contains("antGenerateMain"))
    }

    private fun dependencyNames(project: Project, task: String) =
        project.tasks.getByName(task).taskDependencies.getDependencies(null).map { it.name }

    @Test
    fun `fails when called twice or when a build is added afterwards`(@TempDir workDir: File) {
        val project = mpsJsonProject(workDir)
        val mpsDefaults = project.extensions.getByType(MpsDefaultsExtension::class.java)
        mpsDefaults.makeModulesSeparately()

        assertThrows<GradleException> { mpsDefaults.makeModulesSeparately() }

        @Suppress("UNCHECKED_CAST")
        val mpsBuilds = project.extensions.getByName("mpsBuilds") as org.gradle.api.PolymorphicDomainObjectContainer<MpsBuild>
        assertThrows<GradleException> { mpsBuilds.create("other", MainBuild::class.java) }
    }

    @Test
    fun `opted-in build makes modules instead of running Ant generate and packages the same jars`(@TempDir workDir: File) {
        MpsJsonFixture.writeTo(workDir)

        val result = GradleRunner.create()
            .withProjectDir(workDir)
            .withPluginClasspath()
            .withArguments("assemble")
            .build()

        assertEquals(TaskOutcome.SUCCESS, result.task(":make_com.specificlanguages.json")?.outcome)
        assertEquals(TaskOutcome.SUCCESS, result.task(":make_com.specificlanguages.json.build.common")?.outcome)
        assertEquals(TaskOutcome.SUCCESS, result.task(":generateBuildScripts")?.outcome)
        assertNull(result.task(":antGenerateMain"), "Ant generate should not run")
        assertEquals(TaskOutcome.SUCCESS, result.task(":assembleMain")?.outcome)

        val languageClasses = workDir.resolve("languages/com.specificlanguages.json/classes_gen")
        assertThat(languageClasses.walkTopDown().count { it.name.endsWith(".class") }, greaterThan(0))

        val zip = workDir.resolve("build/distributions/mps-json-1.0.0-test.zip")
        val languageJarEntries = ZipFile(zip).use { outer ->
            val entry = outer.entries().asSequence().single { it.name.endsWith("/languages/mps-json/$LANGUAGE_JAR") }
            val jar = workDir.resolve("build/tmp/$LANGUAGE_JAR")
            outer.getInputStream(entry).use { input -> jar.outputStream().use { input.copyTo(it) } }
            ZipFile(jar).use { inner -> inner.entries().asSequence().map { it.name }.toList() }
        }
        assertThat(languageJarEntries, hasItem("com/specificlanguages/json/editor/JsonArray_Editor.class"))
    }

    @Test
    fun `declares each output directory under its own name and the models as inputs`(@TempDir tempDir: File) {
        val workDir = tempDir.canonicalFile
        val project = mpsJsonProject(workDir)
        val language = workDir.resolve("languages/com.specificlanguages.json")
        project.extensions.getByType(MpsDefaultsExtension::class.java).makeModulesSeparately()
        (project as ProjectInternal).evaluate()

        val makeTask = project.tasks.getByName("make_com.specificlanguages.json") as MakeModuleCycle
        assertEquals(
            mapOf(
                "com.specificlanguages.json/classes_gen" to language.resolve("classes_gen"),
                "com.specificlanguages.json/source_gen" to language.resolve("source_gen"),
                "com.specificlanguages.json/source_gen.caches" to language.resolve("source_gen.caches"),
            ),
            makeTask.namedOutputDirectories.get(),
        )
        assertEquals(makeTask.namedOutputDirectories.get().values.toSet(), makeTask.outputDirectories.files)
        assertThat(
            makeTask.moduleSources.files,
            hasItem(language.resolve("models/com.specificlanguages.json.editor.mps")),
        )
    }

    @Test
    fun `declares the build scripts and the build solution models as outputs and inputs of generateBuildScripts`(@TempDir tempDir: File) {
        val workDir = tempDir.canonicalFile
        val project = mpsJsonProject(workDir)
        project.extensions.getByType(MpsDefaultsExtension::class.java).makeModulesSeparately()
        (project as ProjectInternal).evaluate()

        val generateBuildScripts = project.tasks.getByName("generateBuildScripts") as MakeBuildSolutions
        val buildSolution = workDir.resolve("solutions/com.specificlanguages.json.build")
        assertEquals(
            mapOf("com.specificlanguages.json.build/com.specificlanguages.json" to workDir.resolve("build.xml")),
            generateBuildScripts.namedBuildScripts.get(),
        )
        assertEquals(
            mapOf(
                "com.specificlanguages.json.build/classes_gen" to buildSolution.resolve("classes_gen"),
                "com.specificlanguages.json.build/source_gen" to buildSolution.resolve("source_gen"),
                "com.specificlanguages.json.build/source_gen.caches" to buildSolution.resolve("source_gen.caches"),
            ),
            generateBuildScripts.namedOutputDirectories.get(),
        )
        val buildModel = buildSolution.resolve("models/com.specificlanguages.json.build.mps")
        assertThat(generateBuildScripts.moduleSources.files, hasItem(buildModel))
        assertThat(
            generateBuildScripts.buildModuleDescriptors.files,
            hasItem(workDir.resolve("languages/com.specificlanguages.json/com.specificlanguages.json.mpl")),
        )
    }

    @Test
    fun `generateBuildScripts doesn't track its state if the project doesn't opt in`(@TempDir workDir: File) {
        val project = mpsJsonProject(workDir)
        (project as ProjectInternal).evaluate()

        val generateBuildScripts = project.tasks.getByName("generateBuildScripts") as TaskInternal
        assertTrue(generateBuildScripts.reasonNotToTrackState.isPresent)
    }
}
