package com.specificlanguages.mps

import com.specificlanguages.mps.internal.worker.protocol.GeneratorOptions
import com.specificlanguages.mps.scenario.MpsJsonFixture
import com.specificlanguages.mps.scenario.MpsProjectBuilder
import com.specificlanguages.mps.scenario.MpsProjectBuilder.MpsBuildProject
import java.io.File
import java.util.UUID
import java.util.zip.ZipFile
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

class MakeTaskTest {
    companion object {
        private const val LANGUAGE_JAR = "com.specificlanguages.json.jar"
    }

    /**
     * A project in [workDir], which holds an MPS project, with the plugin applied and no MPS builds. The project is
     * configured by the test; evaluating it must not run a build script that came with the MPS project.
     */
    private fun pluginProject(workDir: File): Project {
        workDir.resolve("build.gradle.kts").delete()
        workDir.resolve("settings.gradle.kts").delete()
        val project = ProjectBuilder.builder().withProjectDir(workDir).build()
        project.plugins.apply("com.specificlanguages.mps")
        project.extensions.getByType(MpsDefaultsExtension::class.java).mpsHome.set(workDir.resolve("fake-mps"))
        return project
    }

    @Suppress("UNCHECKED_CAST")
    private fun mpsBuilds(project: Project) =
        project.extensions.getByName("mpsBuilds") as org.gradle.api.PolymorphicDomainObjectContainer<MpsBuild>

    private fun mpsJsonProject(workDir: File): Project {
        MpsJsonFixture.directory.copyRecursively(workDir)
        val project = pluginProject(workDir)
        mpsBuilds(project).create("main", MainBuild::class.java) {
            buildSolutionDescriptor.set(
                workDir.resolve("solutions/com.specificlanguages.json.build/com.specificlanguages.json.build.msd")
            )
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
    fun `make tasks run after the clean tasks`(@TempDir workDir: File) {
        val project = mpsJsonProject(workDir)
        project.extensions.getByType(MpsDefaultsExtension::class.java).makeModulesSeparately()
        (project as ProjectInternal).evaluate()

        val makeTasks = project.tasks.withType(MakeTask::class.java).toList()
        assertThat(makeTasks.map { it.name }, hasItems("generateBuildScripts", "make_com.specificlanguages.json"))
        for (task in makeTasks) {
            assertThat(
                task.name,
                task.mustRunAfter.getDependencies(task).map { it.name },
                hasItems("clean", "cleanMpsGenerated"),
            )
        }
    }

    @Test
    fun `registers no make tasks of modules if the project doesn't opt in`(@TempDir workDir: File) {
        val project = mpsJsonProject(workDir)
        (project as ProjectInternal).evaluate()

        assertEquals(emptyList<String>(), project.tasks.matching { it.group == "mps make" }.map { it.name })
        assertThat(dependencyNames(project, "generateMain"), contains("antGenerateMain"))
    }

    @Test
    fun `test builds make their modules separately too, after the modules they use`(@TempDir workDir: File) {
        MpsProjectBuilder()
            .apply {
                language("l")
                solution("a")
                testSolution("t", dependsOn = "l")
            }
            .writeTo(workDir, workDir.resolve("build-cache"))
        val project = pluginProject(workDir)
        createScenarioBuilds(project, workDir)
        project.extensions.getByType(MpsDefaultsExtension::class.java).makeModulesSeparately()
        (project as ProjectInternal).evaluate()

        assertThat(dependencyNames(project, "generateTests"), containsInAnyOrder("make_t", "generateBuildScripts"))
        assertThat(dependencyNames(project, "make_t"), hasItem("make_l"))
        // Each make task makes its modules with the generator options and Java level of the MPS build that lists them.
        // The generator options of the tests build don't set "create static references", the defaults do.
        val testsMakeTask = project.tasks.getByName("make_t") as MakeModuleCycle
        assertEquals(MpsProjectBuilder.TESTS_PARALLEL_THREADS, testsMakeTask.generatorOptions.parallelThreads.get())
        assertEquals(false, testsMakeTask.generatorOptions.createStaticRefs.get())
        assertEquals(MpsProjectBuilder.TESTS_JAVA_LEVEL, testsMakeTask.javaLevel.orNull)
        val mainMakeTask = project.tasks.getByName("make_l") as MakeModuleCycle
        assertEquals(GeneratorOptions.DEFAULTS.parallelThreads, mainMakeTask.generatorOptions.parallelThreads.get())
        assertEquals(true, mainMakeTask.generatorOptions.createStaticRefs.get())
        assertNull(mainMakeTask.javaLevel.orNull)
    }

    @Test
    fun `makes the modules that the builds list also if the MPS project doesn't contain them`(@TempDir workDir: File) {
        MpsProjectBuilder(listsOnlyBuildSolution = true)
            .apply {
                language("l")
                solution("a", dependsOn = "l")
                testSolution("t", dependsOn = "a")
            }
            .writeTo(workDir, workDir.resolve("build-cache"))
        val project = pluginProject(workDir)
        createScenarioBuilds(project, workDir)
        project.extensions.getByType(MpsDefaultsExtension::class.java).makeModulesSeparately()
        (project as ProjectInternal).evaluate()

        assertEquals(
            listOf("make_a", "make_l", "make_t"),
            project.tasks.matching { it.group == "mps make" }.map { it.name }.sorted(),
        )
        assertThat(dependencyNames(project, "make_t"), hasItem("make_a"))
    }

    @Test
    fun `generateBuildScripts loads the generation closure of the build solution, the published variant its runtime closure`(
        @TempDir workDir: File
    ) {
        MpsProjectBuilder(listsOnlyBuildSolution = true)
            .apply {
                language("l")
                solution("a")
            }
            .writeTo(workDir, workDir.resolve("build-cache"))
        // The build solution depends on solution a and uses language l.
        val buildSolution = workDir.resolve(MpsProjectBuilder.BUILD_SOLUTION_DESCRIPTOR)
        val a = UUID.nameUUIDFromBytes("a".toByteArray())
        val l = UUID.nameUUIDFromBytes("l".toByteArray())
        buildSolution.writeText(
            buildSolution
                .readText()
                .replace("<dependencies>", """<dependencies><dependency reexport="false">$a(a)</dependency>""")
                .replace(
                    "</solution>",
                    """<languageVersions><language slang="l:$l:l" version="0" /></languageVersions></solution>""",
                )
        )
        val project = pluginProject(workDir)
        createScenarioBuilds(project, workDir)
        (project as ProjectInternal).evaluate()

        val generateBuildScripts = project.tasks.getByName("generateBuildScripts") as MakeBuildSolutions
        assertThat(
            generateBuildScripts.modulesToLoad.files.map { it.relativeTo(workDir).invariantSeparatorsPath },
            containsInAnyOrder("languages/l/l.mpl", "solutions/a/a.msd"),
        )
        val variant = project.configurations.getByName("apiElements").outgoing.variants.getByName("buildSolutions")
        val published = variant.artifacts.files.files.map { it.relativeTo(workDir).invariantSeparatorsPath }
        // Loading the build solution also needs language l, which the variant doesn't publish yet: see
        // registerBuildSolutionsVariant.
        assertThat(published, hasItems(MpsProjectBuilder.BUILD_SOLUTION_DESCRIPTOR, "solutions/a/a.msd"))
    }

    @Test
    fun `fails when the descriptor of a module that a build lists doesn't exist`(@TempDir workDir: File) {
        MpsProjectBuilder().apply { solution("a") }.writeTo(workDir, workDir.resolve("build-cache"))
        workDir.resolve("solutions/a/a.msd").delete()
        val project = pluginProject(workDir)
        createScenarioBuilds(project, workDir)
        val mpsDefaults = project.extensions.getByType(MpsDefaultsExtension::class.java)

        val e = assertThrows<GradleException> { mpsDefaults.makeModulesSeparately() }

        assertThat(
            generateSequence<Throwable>(e) { it.cause }.map { it.message.orEmpty() }.toList(),
            hasItem(containsString("Module a of build main not found")),
        )
    }

    /** The MPS builds that [MpsProjectBuilder] declares in the build script that [pluginProject] deletes. */
    private fun createScenarioBuilds(project: Project, workDir: File) {
        val mpsBuilds = mpsBuilds(project)
        val buildSolution = workDir.resolve(MpsProjectBuilder.BUILD_SOLUTION_DESCRIPTOR)
        val main =
            mpsBuilds.create(MpsBuildProject.MAIN.buildName, MainBuild::class.java) {
                buildSolutionDescriptor.set(buildSolution)
                buildFile.set(workDir.resolve(MpsBuildProject.MAIN.buildFile))
                buildArtifactsDirectory.set(project.layout.buildDirectory.dir("artifacts/main"))
            }
        mpsBuilds.create(MpsBuildProject.TESTS.buildName, TestBuild::class.java) {
            dependsOn(main)
            buildSolutionDescriptor.set(buildSolution)
            buildFile.set(workDir.resolve(MpsBuildProject.TESTS.buildFile))
            buildArtifactsDirectory.set(project.layout.buildDirectory.dir("artifacts/tests"))
        }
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
        val mpsBuilds =
            project.extensions.getByName("mpsBuilds") as org.gradle.api.PolymorphicDomainObjectContainer<MpsBuild>
        assertThrows<GradleException> { mpsBuilds.create("other", MainBuild::class.java) }
    }

    @Test
    fun `opted-in build makes modules instead of running Ant generate and packages the same jars`(
        @TempDir workDir: File
    ) {
        MpsJsonFixture.writeTo(workDir)

        val result =
            GradleRunner.create().withProjectDir(workDir).withPluginClasspath().withArguments("assemble").build()

        assertEquals(TaskOutcome.SUCCESS, result.task(":make_com.specificlanguages.json")?.outcome)
        assertEquals(TaskOutcome.SUCCESS, result.task(":make_com.specificlanguages.json.build.common")?.outcome)
        assertEquals(TaskOutcome.SUCCESS, result.task(":generateBuildScripts")?.outcome)
        assertNull(result.task(":antGenerateMain"), "Ant generate should not run")
        assertEquals(TaskOutcome.SUCCESS, result.task(":assembleMain")?.outcome)

        val languageClasses = workDir.resolve("languages/com.specificlanguages.json/classes_gen")
        assertThat(languageClasses.walkTopDown().count { it.name.endsWith(".class") }, greaterThan(0))

        val zip = workDir.resolve("build/distributions/mps-json-1.0.0-test.zip")
        val languageJarEntries =
            ZipFile(zip).use { outer ->
                val entry =
                    outer.entries().asSequence().single { it.name.endsWith("/languages/mps-json/$LANGUAGE_JAR") }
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
            listOf(
                language.resolve("source_gen"),
                language.resolve("source_gen.caches"),
                language.resolve("classes_gen"),
            ),
            makeTask.outputDirectories.files.toList(),
        )
        assertThat(
            makeTask.moduleSources.files,
            hasItem(language.resolve("models/com.specificlanguages.json.editor.mps")),
        )
        // The build model has no generator options, so the task gets the defaults of MPS's build language.
        assertEquals(8, makeTask.generatorOptions.parallelThreads.get())
    }

    @Test
    fun `declares the build scripts and the build solution models as outputs and inputs of generateBuildScripts`(
        @TempDir tempDir: File
    ) {
        val workDir = tempDir.canonicalFile
        val project = mpsJsonProject(workDir)
        project.extensions.getByType(MpsDefaultsExtension::class.java).makeModulesSeparately()
        (project as ProjectInternal).evaluate()

        val generateBuildScripts = project.tasks.getByName("generateBuildScripts") as MakeBuildSolutions
        val buildSolution = workDir.resolve("solutions/com.specificlanguages.json.build")
        assertEquals(
            setOf(workDir.resolve("build.xml")),
            generateBuildScripts.antBuildScripts.files,
        )
        assertEquals(
            listOf(
                buildSolution.resolve("source_gen"),
                buildSolution.resolve("source_gen.caches"),
                buildSolution.resolve("classes_gen"),
            ),
            generateBuildScripts.outputDirectories.files.toList(),
        )
        val buildModel = buildSolution.resolve("models/com.specificlanguages.json.build.mps")
        assertThat(generateBuildScripts.moduleSources.files, hasItem(buildModel))
        assertThat(
            generateBuildScripts.buildModuleDescriptors.files,
            hasItem(workDir.resolve("languages/com.specificlanguages.json/com.specificlanguages.json.mpl")),
        )
    }

    @Test
    fun `worker settings configured by type before the plugin is applied are kept`(@TempDir workDir: File) {
        val project = ProjectBuilder.builder().withProjectDir(workDir).build()
        project.tasks.withType(MakeTask::class.java).configureEach {
            maxHeapSize.set("4g")
            workerDirectory.set(workDir.resolve("worker"))
        }
        project.plugins.apply("com.specificlanguages.mps")

        val generateBuildScripts = project.tasks.getByName("generateBuildScripts") as MakeBuildSolutions
        assertEquals("4g", generateBuildScripts.maxHeapSize.get())
        assertEquals(workDir.resolve("worker"), generateBuildScripts.workerDirectory.get().asFile)
    }

    @Test
    fun `generator options keep each option on the way to the make worker`(@TempDir workDir: File) {
        val options = GeneratorOptions(true, 3, false, true, false)
        val makeOptions =
            ProjectBuilder.builder()
                .withProjectDir(workDir)
                .build()
                .objects
                .newInstance(MakeGeneratorOptions::class.java)
        makeOptions.set(options)
        assertEquals(options, makeOptions.toProtocol())
        assertEquals(
            listOf(true, false, true, false),
            with(makeOptions) {
                listOf(strict, inplace, hideWarnings, createStaticRefs).map { it.get() }
            },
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
