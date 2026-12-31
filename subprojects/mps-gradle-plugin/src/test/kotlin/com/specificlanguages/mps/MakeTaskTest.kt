package com.specificlanguages.mps

import com.specificlanguages.mps.internal.make.DefaultMakeBuildSolutionsUsingWorker
import com.specificlanguages.mps.internal.make.DefaultMakeModuleCycle
import com.specificlanguages.mps.internal.make.MakeBuildSolutionsUsingBackend
import com.specificlanguages.mps.internal.make.MakeGeneratorOptions
import com.specificlanguages.mps.internal.make.TestModules
import com.specificlanguages.mps.internal.worker.protocol.GeneratorOptions
import com.specificlanguages.mps.scenario.MpsJsonFixture
import com.specificlanguages.mps.scenario.MpsProjectBuilder
import com.specificlanguages.mps.scenario.MpsProjectBuilder.MpsBuildProject
import java.io.File
import java.util.UUID
import java.util.zip.ZipFile
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.attributes.Attribute
import org.gradle.api.internal.TaskInternal
import org.gradle.api.internal.project.ProjectInternal
import org.gradle.testfixtures.ProjectBuilder
import org.gradle.testkit.runner.TaskOutcome
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.containsInAnyOrder
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.endsWith
import org.hamcrest.Matchers.greaterThan
import org.hamcrest.Matchers.hasItem
import org.hamcrest.Matchers.hasItems
import org.hamcrest.Matchers.not
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir

class MakeTaskTest {
    @Test
    fun `registers one make task per module and makes generate depend on the make tasks`(@TempDir workDir: File) {
        val project = mpsJsonProject(workDir)
        mps(project).makeModulesSeparately()
        (project as ProjectInternal).evaluate()

        val moduleCycleMakeTasks = project.tasks.matching { it.group == "mps make" }.map { it.name }.sorted()
        // The build also lists its build solution, which makeBuildSolutionsUsingWorker makes.
        assertEquals(
            listOf("make_com.specificlanguages.json", "make_com.specificlanguages.json.build.common"),
            moduleCycleMakeTasks,
        )

        assertThat(
            dependencyNames(project, "generateMain"),
            containsInAnyOrder(*(moduleCycleMakeTasks + "generateAntBuildScripts").toTypedArray()),
        )
    }

    @Test
    fun `make tasks run after the clean tasks`(@TempDir workDir: File) {
        val project = mpsJsonProject(workDir)
        mps(project).makeModulesSeparately()
        (project as ProjectInternal).evaluate()

        val makeTasks = project.tasks.withType(MakeTask::class.java).toList()
        assertThat(
            makeTasks.map { it.name },
            hasItems("makeBuildSolutionsUsingWorker", "make_com.specificlanguages.json"),
        )
        for (task in makeTasks) {
            assertThat(
                task.name,
                task.mustRunAfter.getDependencies(task).map { it.name },
                hasItems("clean", "cleanMpsGenerated"),
            )
        }
    }

    @Test
    fun `registers no make tasks of modules if the Gradle project doesn't opt in`(@TempDir workDir: File) {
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
        mps(project).makeModulesSeparately()
        (project as ProjectInternal).evaluate()

        assertThat(dependencyNames(project, "generateTests"), containsInAnyOrder("make_t", "generateAntBuildScripts"))
        assertThat(dependencyNames(project, "make_t"), hasItem("make_l"))
        // Each make task makes its modules with the generator options and Java level of the MPS build that lists them.
        // The generator options of the tests build don't set "create static references", the defaults do.
        val testsMakeTask = project.tasks.getByName("make_t") as DefaultMakeModuleCycle
        assertEquals(MpsProjectBuilder.TESTS_PARALLEL_THREADS, testsMakeTask.generatorOptions.parallelThreads.get())
        assertEquals(false, testsMakeTask.generatorOptions.createStaticRefs.get())
        assertEquals(MpsProjectBuilder.TESTS_JAVA_LEVEL, testsMakeTask.javaLevel.orNull)
        val mainMakeTask = project.tasks.getByName("make_l") as DefaultMakeModuleCycle
        assertEquals(GeneratorOptions.DEFAULTS.parallelThreads, mainMakeTask.generatorOptions.parallelThreads.get())
        assertEquals(true, mainMakeTask.generatorOptions.createStaticRefs.get())
        assertNull(mainMakeTask.javaLevel.orNull)
    }

    @Test
    fun `makeBuildSolutionsUsingWorker loads the generation closure of the build solution, the published variant its runtime closure`(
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
        )
        buildSolution
            .resolveSibling("models/uses.mps")
            .writeText(
                """
            <model ref="r:uses(uses)">
              <persistence version="9" />
              <languages><use id="$l" name="l" version="0" /></languages>
            </model>
            """
                    .trimIndent()
            )
        val buildDepsFile = com.specificlanguages.mps.deps.ModuleDepsFile.depsFileFor(buildSolution.toPath())
        val existingBuildSol =
            com.specificlanguages.mps.deps.ModuleDepsJson.read(buildDepsFile).modules().single()
                as com.specificlanguages.mps.deps.SolutionDeps
        com.specificlanguages.mps.deps.ModuleDepsJson.write(
            buildDepsFile,
            com.specificlanguages.mps.deps.ModuleDepsFile.v1(
                listOf(
                    com.specificlanguages.mps.deps.SolutionDeps(
                        existingBuildSol.name(),
                        existingBuildSol.id(),
                        existingBuildSol.made(),
                        existingBuildSol.sources(),
                        existingBuildSol.outputRoot(),
                        existingBuildSol.outputs(),
                        mapOf(
                            com.specificlanguages.mps.deps.ModuleDeps.SCOPE_DEFAULT to
                                listOf(com.specificlanguages.mps.deps.ModuleId(a.toString()))
                        ),
                        listOf(com.specificlanguages.mps.deps.ModuleId(l.toString())),
                        existingBuildSol.importedDevKits(),
                        existingBuildSol.engagedLanguages(),
                        existingBuildSol.buildProjects(),
                    )
                )
            ),
        )
        val project = pluginProject(workDir)
        createScenarioBuilds(project, workDir)
        mps(project).makeModulesSeparately()
        (project as ProjectInternal).evaluate()

        val makeBuildSolutionsUsingWorker =
            project.tasks.getByName("makeBuildSolutionsUsingWorker") as DefaultMakeBuildSolutionsUsingWorker
        assertThat(
            makeBuildSolutionsUsingWorker.modulesToLoad.files.map { it.relativeTo(workDir).invariantSeparatorsPath },
            containsInAnyOrder(MpsProjectBuilder.BUILD_SOLUTION_DESCRIPTOR, "languages/l/l.mpl", "solutions/a/a.msd"),
        )
        val variant = project.configurations.getByName("apiElements").outgoing.variants.getByName("buildSolutions")
        val published = variant.artifacts.files.files.map { it.relativeTo(workDir).invariantSeparatorsPath }
        // Loading the build solution also needs language l, which the variant doesn't publish yet: see
        // populateBuildSolutionsVariant in publication.kt.
        assertThat(published, hasItems(MpsProjectBuilder.BUILD_SOLUTION_DESCRIPTOR, "solutions/a/a.msd"))
    }

    @Test
    fun `unpublished main builds set before makeModulesSeparately are omitted from buildSolutions and module variants`(
        @TempDir workDir: File
    ) {
        MpsProjectBuilder(listsOnlyBuildSolution = true)
            .apply { solution("a") }
            .writeTo(workDir, workDir.resolve("build-cache"))
        val project = pluginProject(workDir)
        createScenarioBuilds(project, workDir)
        mpsBuilds(project).withType(MainBuild::class.java).configureEach { published.set(false) }
        mps(project).makeModulesSeparately()
        (project as ProjectInternal).evaluate()
        // Registering the module cycle make tasks plans them even for unpublished main builds.
        assertThat(project.tasks.matching { it.group == "mps make" }.map { it.name }, hasItems("make_a"))

        val variants = project.configurations.getByName("apiElements").outgoing.variants
        assertEquals(emptySet<File>(), variants.getByName("buildSolutions").artifacts.files.files)
        assertEquals(emptyList<String>(), variants.names.filter { it.startsWith("mpsModule_") })
    }

    @Test
    fun `non-opted-in variants stay lazy and querying buildSolutions does not finalize properties`(
        @TempDir workDir: File
    ) {
        val project = pluginProject(workDir)
        val mps = mps(project)
        val main = mps.builds.create("main", MainBuild::class.java)
        (project as ProjectInternal).evaluate()

        val variants = project.configurations.getByName("apiElements").outgoing.variants
        assertEquals(emptySet<File>(), variants.getByName("buildSolutions").artifacts.files.files)

        // Snapshotted properties remain mutable because MakeTaskPlan was never evaluated.
        mps.pathVariables.put("late", workDir)
        main.buildSolutionDescriptor.set(workDir.resolve("build.msd"))
        main.antBuildScript.set(workDir.resolve("build.xml"))
        main.published.set(false)

        assertEquals(emptySet<File>(), variants.getByName("artifactDirectories").artifacts.files.files)
    }

    @Test
    fun `locks snapshotted properties and builds container when makeModulesSeparately is called`(
        @TempDir workDir: File
    ) {
        MpsProjectBuilder()
            .apply {
                solution("a")
                testSolution("t", dependsOn = "a")
            }
            .writeTo(workDir, workDir.resolve("build-cache"))
        val project = pluginProject(workDir)
        createScenarioBuilds(project, workDir)
        val mps = mps(project)
        val main = mps.builds.getByName("main") as MainBuild
        val tests = mps.builds.getByName("tests") as TestBuild
        var dynamicPublished = true
        main.published.set(project.provider { dynamicPublished })

        mps.makeModulesSeparately()

        // finalizeValueOnRead() caches backing providers on first read, so later flips cannot cause variant drift.
        dynamicPublished = false
        assertEquals(true, main.published.get())

        assertThrows<GradleException> { mps.makeModulesSeparately() }
        assertThrows<GradleException> { mps.builds.create("other", MainBuild::class.java) }
        assertThrows<GradleException> { mps.builds.remove(tests) }
        assertThrows<IllegalStateException> { mps.pathVariables.put("late", workDir) }
        assertThrows<IllegalStateException> { main.published.set(false) }
        assertThrows<IllegalStateException> { main.buildSolutionDescriptor.set(workDir.resolve("other.msd")) }
        assertThrows<IllegalStateException> { main.antBuildScript.set(workDir.resolve("other.xml")) }
        assertThrows<IllegalStateException> { tests.buildSolutionDescriptor.set(workDir.resolve("other.msd")) }
        assertThrows<IllegalStateException> { tests.antBuildScript.set(workDir.resolve("other.xml")) }

        // Properties not snapshotted by MakeTaskPlan remain mutable.
        mps.mpsHome.set(workDir.resolve("other-mps"))
        mps.externalLibraryDirectories.from(workDir.resolve("other-deps"))
        main.artifactsDirectory.set(workDir.resolve("other-artifacts"))
        main.mpsProjectDirectory.set(workDir)
        tests.dependsOn(main)
        mps.bundledDependencies.create("lateDep") {
            destinationDir.set(workDir.resolve("libs"))
            dependency.add(project.files())
        }
    }

    @Test
    fun `opted-in Gradle project makes modules instead of running Ant generate and packages the same jars`(
        @TempDir workDir: File
    ) {
        MpsJsonFixture.writeTo(workDir)

        val result = runner(workDir, "zip").build()

        assertEquals(TaskOutcome.SUCCESS, result.task(":make_com.specificlanguages.json")?.outcome)
        assertEquals(TaskOutcome.SUCCESS, result.task(":make_com.specificlanguages.json.build.common")?.outcome)
        assertEquals(TaskOutcome.SUCCESS, result.task(":makeBuildSolutionsUsingWorker")?.outcome)
        assertNull(result.task(":makeBuildSolutionsUsingBackend"), "execute-generators should not run")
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
        assertThat(languageJarEntries, not(hasItem(endsWith(".deps.json"))))

        // Re-running zip after Ant assembleMain keeps all make tasks up to date, including modules with 0 Java files.
        val second = runner(workDir, "zip").build()
        assertEquals(TaskOutcome.UP_TO_DATE, second.task(":make_com.specificlanguages.json")?.outcome)
        assertEquals(TaskOutcome.UP_TO_DATE, second.task(":make_com.specificlanguages.json.build.common")?.outcome)
        assertEquals(TaskOutcome.UP_TO_DATE, second.task(":makeBuildSolutionsUsingWorker")?.outcome)
    }

    @Test
    fun `declares each output directory under its own name and the models as inputs`(@TempDir tempDir: File) {
        val workDir = tempDir.canonicalFile
        val project = mpsJsonProject(workDir)
        val language = workDir.resolve("languages/com.specificlanguages.json")
        mps(project).makeModulesSeparately()
        (project as ProjectInternal).evaluate()

        val makeTask = project.tasks.getByName("make_com.specificlanguages.json") as DefaultMakeModuleCycle
        assertEquals(
            listOf(
                language.resolve("classes_gen"),
                language.resolve("source_gen"),
                language.resolve("source_gen.caches"),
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
    fun `declares the Ant build scripts and the build solution models as outputs and inputs of makeBuildSolutionsUsingWorker`(
        @TempDir tempDir: File
    ) {
        val workDir = tempDir.canonicalFile
        val project = mpsJsonProject(workDir)
        mps(project).makeModulesSeparately()
        (project as ProjectInternal).evaluate()

        val makeBuildSolutionsUsingWorker =
            project.tasks.getByName("makeBuildSolutionsUsingWorker") as DefaultMakeBuildSolutionsUsingWorker
        val buildSolution = workDir.resolve("solutions/com.specificlanguages.json.build")
        assertEquals(
            setOf(workDir.resolve("build.xml")),
            makeBuildSolutionsUsingWorker.antBuildScripts.files,
        )
        assertEquals(
            listOf(
                buildSolution.resolve("classes_gen"),
                buildSolution.resolve("source_gen"),
                buildSolution.resolve("source_gen.caches"),
            ),
            makeBuildSolutionsUsingWorker.outputDirectories.files.toList(),
        )
        val buildModel = buildSolution.resolve("models/com.specificlanguages.json.build.mps")
        assertThat(makeBuildSolutionsUsingWorker.moduleSources.files, hasItem(buildModel))
        assertThat(
            makeBuildSolutionsUsingWorker.listedModuleDescriptors.files,
            hasItem(workDir.resolve("languages/com.specificlanguages.json/com.specificlanguages.json.mpl")),
        )
    }

    @Test
    fun `worker settings configured by type before the plugin is applied are kept`(@TempDir workDir: File) {
        val buildSol = TestModules(workDir).buildSolution(buildProjects = mapOf("main" to emptyList()))
        val project = ProjectBuilder.builder().withProjectDir(workDir).build()
        project.tasks.withType(MakeTask::class.java).configureEach {
            maxHeapSize.set("4g")
            workerDirectory.set(workDir.resolve("worker"))
        }
        project.plugins.apply("com.specificlanguages.mps")
        mps(project).apply {
            mpsHome.set(workDir.resolve("fake-mps"))
            buildsFromBuildSolutions(buildSol)
            makeModulesSeparately()
        }
        val makeBuildSolutionsUsingWorker =
            project.tasks.getByName("makeBuildSolutionsUsingWorker") as DefaultMakeBuildSolutionsUsingWorker
        assertEquals("4g", makeBuildSolutionsUsingWorker.maxHeapSize.get())
        assertEquals(workDir.resolve("worker"), makeBuildSolutionsUsingWorker.workerDirectory.get().asFile)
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
    fun `generateAntBuildScripts delegates to untracked makeBuildSolutionsUsingBackend if the Gradle project doesn't opt in`(
        @TempDir workDir: File
    ) {
        val project = mpsJsonProject(workDir)
        (project as ProjectInternal).evaluate()

        assertThat(dependencyNames(project, "generateAntBuildScripts"), contains("makeBuildSolutionsUsingBackend"))
        assertNull(project.tasks.findByName("makeBuildSolutionsUsingWorker"))
        val executeGenerators =
            project.tasks.getByName("makeBuildSolutionsUsingBackend") as MakeBuildSolutionsUsingBackend
        assertTrue((executeGenerators as TaskInternal).reasonNotToTrackState.isPresent)
    }

    @Test
    fun `non-opted-in Gradle project exposes no per-module variants and marks artifactDirectories false`(
        @TempDir workDir: File
    ) {
        val project = mpsJsonProject(workDir)
        (project as ProjectInternal).evaluate()

        val variants = project.configurations.getByName("apiElements").outgoing.variants
        val makesSeparately = Attribute.of("com.specificlanguages.mps.makes-modules-separately", String::class.java)
        assertEquals("false", variants.getByName("artifactDirectories").attributes.getAttribute(makesSeparately))
        assertEquals(emptyList<String>(), variants.names.filter { it.startsWith("mpsModule_") })
    }

    @Test
    fun `opted-in Gradle project exposes per-module variants for published main builds and marks artifactDirectories true`(
        @TempDir tempDir: File
    ) {
        val workDir = tempDir.canonicalFile
        MpsProjectBuilder()
            .apply {
                language("l")
                solution("a", dependsOn = "l")
                solution("extLib")
                testSolution("t", dependsOn = "a")
            }
            .writeTo(workDir, workDir.resolve("build-cache"))
        // Mark extLib compile="ext" to confirm unmade published modules still get variants without outputs.
        val extDescriptor = workDir.resolve("solutions/extLib/extLib.msd")
        extDescriptor.writeText(extDescriptor.readText().replace("compile=\"mps\"", "compile=\"ext\""))
        val extDepsFile = com.specificlanguages.mps.deps.ModuleDepsFile.depsFileFor(extDescriptor.toPath())
        val existingExt =
            com.specificlanguages.mps.deps.ModuleDepsJson.read(extDepsFile).modules().single()
                as com.specificlanguages.mps.deps.SolutionDeps
        com.specificlanguages.mps.deps.ModuleDepsJson.write(
            extDepsFile,
            com.specificlanguages.mps.deps.ModuleDepsFile.v1(
                listOf(
                    com.specificlanguages.mps.deps.SolutionDeps(
                        existingExt.name(),
                        existingExt.id(),
                        false,
                        existingExt.sources(),
                        existingExt.outputRoot(),
                        emptyList(),
                        existingExt.dependencies(),
                        existingExt.usedLanguages(),
                        existingExt.importedDevKits(),
                        existingExt.engagedLanguages(),
                        existingExt.buildProjects(),
                    )
                )
            ),
        )

        val project = pluginProject(workDir)
        createScenarioBuilds(project, workDir)
        mps(project).bundledDependencies.create("extLibs") {
            destinationDir.set(workDir.resolve("solutions/sub/../extLib/lib"))
        }

        mps(project).makeModulesSeparately()
        (project as ProjectInternal).evaluate()

        val variants = project.configurations.getByName("apiElements").outgoing.variants
        val contentsAttr = Attribute.of("com.specificlanguages.mps.contents", String::class.java)
        val moduleAttr = Attribute.of("com.specificlanguages.mps.module", String::class.java)
        val makesSeparately = Attribute.of("com.specificlanguages.mps.makes-modules-separately", String::class.java)

        assertEquals("true", variants.getByName("artifactDirectories").attributes.getAttribute(makesSeparately))

        val lId = UUID.nameUUIDFromBytes("l".toByteArray()).toString()
        val aId = UUID.nameUUIDFromBytes("a".toByteArray()).toString()
        val extId = UUID.nameUUIDFromBytes("extLib".toByteArray()).toString()
        val tId = UUID.nameUUIDFromBytes("t".toByteArray()).toString()

        assertTrue("mpsModule_$lId" in variants.names)
        assertTrue("mpsModule_$aId" in variants.names)
        assertTrue("mpsModule_$extId" in variants.names)
        assertNull(variants.findByName("mpsModule_$tId"))

        val aVariant = variants.getByName("mpsModule_$aId")
        assertEquals("module-outputs", aVariant.attributes.getAttribute(contentsAttr))
        assertEquals(aId, aVariant.attributes.getAttribute(moduleAttr))
        assertThat(
            aVariant.artifacts.files.files.map { it.relativeTo(workDir).invariantSeparatorsPath },
            hasItems("solutions/a/a.msd", "solutions/a/models", "solutions/a/classes_gen", "languages/l/l.mpl"),
        )
        assertThat(
            aVariant.artifacts.buildDependencies.getDependencies(null).map { it.name },
            hasItems("make_a", "make_l"),
        )

        val extVariant = variants.getByName("mpsModule_$extId")
        assertEquals(
            setOf("solutions/extLib/extLib.msd", "solutions/extLib/models"),
            extVariant.artifacts.files.files.map { it.relativeTo(workDir).invariantSeparatorsPath }.toSet(),
        )
        assertEquals(
            listOf("resolveExtLibs"),
            extVariant.artifacts.buildDependencies.getDependencies(null).map { it.name },
        )
    }

    @Test
    fun `foreign module IDs get escaped variant names while preserving the raw module attribute`(
        @TempDir tempDir: File
    ) {
        val workDir = tempDir.canonicalFile
        val modules = TestModules(workDir)
        val foreignId = "~foo.bar:baz/qux"
        val foreign = modules.solution("foreign", id = foreignId)
        val buildSolution = modules.buildSolution(buildProjects = mapOf("main" to listOf(foreign)))

        val project = pluginProject(workDir)
        mpsBuilds(project).create("main", MainBuild::class.java) {
            buildSolutionDescriptor.set(buildSolution)
            antBuildScript.set(workDir.resolve("main.xml"))
            artifactsDirectory.set(project.layout.buildDirectory.dir("artifacts/main"))
        }
        mps(project).makeModulesSeparately()
        (project as ProjectInternal).evaluate()

        val variants = project.configurations.getByName("apiElements").outgoing.variants
        val moduleAttr = Attribute.of("com.specificlanguages.mps.module", String::class.java)
        val foreignVariant = variants.getByName("mpsModule_%7Efoo%2Ebar%3Abaz%2Fqux")
        assertEquals(foreignId, foreignVariant.attributes.getAttribute(moduleAttr))
    }

    @Test
    fun `published variant including a build solution depends on makeBuildSolutionsUsingWorker`(
        @TempDir tempDir: File
    ) {
        val workDir = tempDir.canonicalFile
        val modules = TestModules(workDir)
        val helper = modules.solution("helper")
        val initialBuild = modules.buildSolution(buildProjects = mapOf("main" to listOf(helper)))
        val buildSolution =
            modules.buildSolution(
                buildProjects = mapOf("main" to listOf(helper, initialBuild)),
                dependencies = listOf("helper"),
            )

        val project = pluginProject(workDir)
        mpsBuilds(project).create("main", MainBuild::class.java) {
            buildSolutionDescriptor.set(buildSolution)
            antBuildScript.set(workDir.resolve("main.xml"))
            artifactsDirectory.set(project.layout.buildDirectory.dir("artifacts/main"))
        }
        mps(project).makeModulesSeparately()
        (project as ProjectInternal).evaluate()

        val buildVariant =
            project.configurations.getByName("apiElements").outgoing.variants.getByName("mpsModule_build")
        assertEquals(
            setOf("makeBuildSolutionsUsingWorker", "make_helper"),
            buildVariant.artifacts.buildDependencies.getDependencies(null).map { it.name }.toSet(),
        )
    }

    @Test
    fun `MakeModuleCycle and makeBuildSolutionsUsingWorker set externalModuleIds from generation closure`(
        @TempDir workDir: File
    ) {
        val modules = TestModules(workDir)
        val a = modules.solution("a", dependencies = listOf("ext-b", "ext-a"), usedLanguages = listOf("ext-lang"))
        val buildSolution =
            modules.buildSolution(
                buildProjects = mapOf("main" to listOf(a)),
                dependencies = listOf("ext-dep"),
                usedLanguages = listOf("ext-build-lang"),
            )

        val project = pluginProject(workDir)
        mpsBuilds(project).create("main", MainBuild::class.java) {
            buildSolutionDescriptor.set(buildSolution)
            antBuildScript.set(workDir.resolve("main.xml"))
            artifactsDirectory.set(project.layout.buildDirectory.dir("artifacts/main"))
        }
        mps(project).makeModulesSeparately()
        (project as ProjectInternal).evaluate()

        val makeA = project.tasks.getByName("make_a") as DefaultMakeModuleCycle
        val makeBuildSolutionsUsingWorker =
            project.tasks.getByName("makeBuildSolutionsUsingWorker") as DefaultMakeBuildSolutionsUsingWorker
        assertEquals(listOf("ext-a", "ext-b", "ext-lang"), makeA.externalModuleIds.get())
        assertEquals(listOf("ext-build-lang", "ext-dep"), makeBuildSolutionsUsingWorker.externalModuleIds.get())
    }

    @Test
    fun `failing makeBuildSolutionsUsingWorker preserves existing Ant build scripts`(@TempDir workDir: File) {
        val modules = TestModules(workDir)
        val unmade = modules.solution("unmade")
        val buildSolution =
            modules.buildSolution(buildProjects = mapOf("main" to listOf(unmade)), dependencies = listOf("unmade"))
        val existingBuildScript = workDir.resolve("main.xml").apply { writeText("<project name=\"tracked\"/>") }
        workDir
            .resolve("build.gradle.kts")
            .writeText(
                gradleBuildScript(
                    buildSolutionPath = buildSolution.relativeTo(workDir).invariantSeparatorsPath,
                    buildName = "main",
                    useFakeWorker = true,
                )
            )

        val result = runner(workDir, ":generateAntBuildScripts").buildAndFail()

        assertEquals(TaskOutcome.FAILED, result.task(":makeBuildSolutionsUsingWorker")?.outcome)
        assertThat(result.output, containsString("Module unmade.msd is loaded but was not made."))
        assertTrue(existingBuildScript.isFile, "existing Ant build script should not be deleted on failure")
        assertEquals("<project name=\"tracked\"/>", existingBuildScript.readText())
        assertFalse(
            workDir.resolve("build/source_gen").exists(),
            "output directories should not be created when the make task fails",
        )
    }

    @Test
    fun `generate covers generateAntBuildScripts and all module cycle make tasks across all MPS builds`(
        @TempDir workDir: File
    ) {
        val modules = TestModules(workDir)
        val lang = modules.language("lang")
        val internal = modules.solution("internal", usedLanguages = listOf("lang"))
        val testSol = modules.solution("testSol", dependencies = listOf("internal"))
        val buildSolution =
            modules.buildSolution(
                buildProjects =
                    mapOf(
                        "main" to listOf(lang),
                        "internal" to listOf(internal),
                        "tests" to listOf(testSol),
                    )
            )

        val project = pluginProject(workDir)
        val mainBuild =
            mpsBuilds(project).create("main", MainBuild::class.java) {
                buildSolutionDescriptor.set(buildSolution)
                antBuildScript.set(workDir.resolve("main.xml"))
                artifactsDirectory.set(project.layout.buildDirectory.dir("artifacts/main"))
            }
        mpsBuilds(project).create("internal", MainBuild::class.java) {
            published.set(false)
            dependsOn(mainBuild)
            buildSolutionDescriptor.set(buildSolution)
            antBuildScript.set(workDir.resolve("internal.xml"))
            artifactsDirectory.set(project.layout.buildDirectory.dir("artifacts/internal"))
        }
        mpsBuilds(project).create("tests", TestBuild::class.java) {
            dependsOn(mainBuild)
            buildSolutionDescriptor.set(buildSolution)
            antBuildScript.set(workDir.resolve("tests.xml"))
            artifactsDirectory.set(project.layout.buildDirectory.dir("artifacts/tests"))
        }
        mps(project).makeModulesSeparately()
        (project as ProjectInternal).evaluate()

        assertThat(
            dependencyNames(project, "generate"),
            containsInAnyOrder("generateAntBuildScripts", "generateMain", "generateInternal", "generateTests"),
        )

        val allModuleCycleTasks = project.tasks.withType(MakeModuleCycle::class.java).map { it.name }.toSet()
        assertThat(
            allModuleCycleTasks,
            containsInAnyOrder("make_lang", "make_lang.generator", "make_internal", "make_testSol"),
        )

        val reachable = transitiveDependencyNames(project, "generate")
        assertThat(
            reachable,
            hasItems(
                *(allModuleCycleTasks + "generateAntBuildScripts" + "makeBuildSolutionsUsingWorker").toTypedArray()
            ),
        )
        for (excluded in
            listOf(
                "makeBuildSolutionsUsingBackend",
                "antGenerateMain",
                "antGenerateInternal",
                "antGenerateTests",
                "assembleMain",
                "assembleInternal",
                "checkTests",
                "zip",
            )) {
            assertThat("generate should not depend on :$excluded", reachable, not(hasItem(excluded)))
        }
    }
}

private const val LANGUAGE_JAR = "com.specificlanguages.json.jar"

private fun mpsJsonProject(workDir: File): Project {
    MpsJsonFixture.directory.copyRecursively(workDir)
    val project = pluginProject(workDir)
    mpsBuilds(project).create("main", MainBuild::class.java) {
        buildSolutionDescriptor.set(
            workDir.resolve("solutions/com.specificlanguages.json.build/com.specificlanguages.json.build.msd")
        )
        antBuildScript.set(workDir.resolve("build.xml"))
        artifactsDirectory.set(project.layout.buildDirectory.dir("artifacts/com.specificlanguages.json"))
    }
    return project
}

private fun dependencyNames(project: Project, task: String) =
    project.tasks.getByName(task).taskDependencies.getDependencies(null).map { it.name }

private fun transitiveDependencyNames(project: Project, taskName: String): Set<String> {
    val visited = mutableSetOf<String>()
    val queue = ArrayDeque(dependencyNames(project, taskName))
    while (queue.isNotEmpty()) {
        val next = queue.removeFirst()
        if (visited.add(next)) {
            queue.addAll(dependencyNames(project, next))
        }
    }
    return visited
}

internal fun mps(project: Project) = project.extensions.getByType(MpsExtension::class.java)

/**
 * A Gradle project in [workDir], which holds an MPS project, with the plugin applied and no MPS builds. The Gradle
 * project is configured by the test; evaluating it must not run a Gradle build script that came with the MPS project.
 */
internal fun pluginProject(workDir: File): Project {
    workDir.resolve("build.gradle.kts").delete()
    workDir.resolve("settings.gradle.kts").delete()
    val project = ProjectBuilder.builder().withProjectDir(workDir).build()
    project.plugins.apply("com.specificlanguages.mps")
    mps(project).mpsHome.set(workDir.resolve("fake-mps"))
    return project
}

internal fun mpsBuilds(project: Project) = mps(project).builds

/** The MPS builds that [MpsProjectBuilder] declares in the build script that [pluginProject] deletes. */
internal fun createScenarioBuilds(project: Project, workDir: File) {
    val builds = mpsBuilds(project)
    val buildSolution = workDir.resolve(MpsProjectBuilder.BUILD_SOLUTION_DESCRIPTOR)
    val main =
        builds.create(MpsBuildProject.MAIN.buildName, MainBuild::class.java) {
            buildSolutionDescriptor.set(buildSolution)
            antBuildScript.set(workDir.resolve(MpsBuildProject.MAIN.antBuildScript))
            artifactsDirectory.set(project.layout.buildDirectory.dir("artifacts/main"))
        }
    builds.create(MpsBuildProject.TESTS.buildName, TestBuild::class.java) {
        dependsOn(main)
        buildSolutionDescriptor.set(buildSolution)
        antBuildScript.set(workDir.resolve(MpsBuildProject.TESTS.antBuildScript))
        artifactsDirectory.set(project.layout.buildDirectory.dir("artifacts/tests"))
    }
}
