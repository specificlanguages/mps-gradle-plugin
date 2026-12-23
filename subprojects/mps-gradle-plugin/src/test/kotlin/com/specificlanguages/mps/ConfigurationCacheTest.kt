package com.specificlanguages.mps

import com.specificlanguages.mps.internal.make.TestModules
import com.specificlanguages.mps.scenario.BuildModelXml
import com.specificlanguages.mps.scenario.buildModelXml
import java.io.File
import org.gradle.testkit.runner.TaskOutcome
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.not
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class ConfigurationCacheTest {

    @Test
    fun `clean deletes the generated directories and keeps the configuration cache reusable`(
        @TempDir projectDir: File
    ) {
        projectDir.resolve("settings.gradle.kts").writeText("""rootProject.name = "clean-test"""")
        projectDir
            .resolve("build.gradle.kts")
            .writeText(
                """
                import com.specificlanguages.mps.MainBuild

                plugins {
                    id("com.specificlanguages.mps")
                }

                mps.builds {
                    create<MainBuild>("main")
                }
                """
                    .trimIndent()
            )

        val generatedDirs =
            listOf("source_gen", "source_gen.caches", "classes_gen", "test_gen", "test_gen.caches").map {
                projectDir.resolve("solutions/sample/$it")
            }
        val source = projectDir.resolve("solutions/sample/models/sample.mps")

        fun createGeneratedDirs() {
            generatedDirs.forEach {
                it.mkdirs()
                it.resolve("Generated.java").writeText("")
            }
        }

        source.parentFile.mkdirs()
        source.writeText("")
        createGeneratedDirs()

        val first = runner(projectDir, "clean", "--configuration-cache").build()
        assertEquals(TaskOutcome.SUCCESS, first.task(":cleanMpsGenerated")?.outcome)
        generatedDirs.forEach { assertFalse(it.exists(), "$it should be deleted") }
        assertTrue(source.exists(), "$source should be kept")

        createGeneratedDirs()

        val second = runner(projectDir, "clean", "--configuration-cache").build()
        assertThat(second.output, containsString("Reusing configuration cache."))
        generatedDirs.forEach { assertFalse(it.exists(), "$it should be deleted") }
    }

    @Test
    fun `RunAnt runs after clean in the same build`(@TempDir projectDir: File) {
        writeAntTestGradleBuild(
            projectDir,
            projectName = "run-ant-test",
            imports = listOf("com.specificlanguages.mps.RunAnt"),
            body =
                """
                tasks.register<RunAnt>("runAnt") {
                    buildFile = layout.projectDirectory.file("build.xml")
                    targets = listOf("hello")
                }
                """,
        )
        projectDir
            .resolve("build.xml")
            .writeText(
                """
                <project name="hello">
                    <target name="hello">
                        <echo message="Hello from Ant"/>
                    </target>
                </project>
                """
                    .trimIndent()
            )

        // The first build creates the build directory, so that `clean` in the second one has something to delete.
        runner(projectDir, "runAnt", "--configuration-cache").build()

        val result = runner(projectDir, "clean", "runAnt", "--configuration-cache").build()
        assertEquals(TaskOutcome.SUCCESS, result.task(":runAnt")?.outcome)
        assertThat(result.output, containsString("Hello from Ant"))
    }

    @Test
    fun `editing a module that a published build solution depends on invalidates the configuration cache`(
        @TempDir rootDir: File
    ) {
        rootDir.resolve("settings.gradle.kts").writeText("""include("producer", "consumer")""")
        listOf("producer/.mps", "consumer").forEach { rootDir.resolve(it).mkdirs() }
        rootDir
            .resolve("producer/build.gradle.kts")
            .writeText(
                """
                import com.specificlanguages.mps.MainBuild

                plugins {
                    id("com.specificlanguages.mps")
                }

                mps.builds {
                    create<MainBuild>("main") {
                        buildSolutionDescriptor = file("solutions/build/build.msd")
                        antBuildScript = layout.projectDirectory.file("build.xml")
                        artifactsDirectory = layout.buildDirectory.dir("artifacts")
                    }
                }

                mps.makeModulesSeparately()
                """
                    .trimIndent()
            )
        rootDir
            .resolve("consumer/build.gradle.kts")
            .writeText(
                """
                import com.specificlanguages.mps.MainBuild

                plugins {
                    `java-base`
                    id("com.specificlanguages.mps")
                }

                dependencies {
                    api(project(":producer"))
                    // Not resolved from a repository: no make task runs.
                    mpsMakeWorker(files())
                }

                mps {
                    mpsHome = layout.projectDirectory.dir("fake-mps")
                    javaLauncher = javaToolchains.launcherFor { }
                }

                mps.builds {
                    create<MainBuild>("main") {
                        buildSolutionDescriptor = file("solutions/build/build.msd")
                        antBuildScript = layout.projectDirectory.file("build.xml")
                        artifactsDirectory = layout.buildDirectory.dir("artifacts")
                    }
                }

                mps.makeModulesSeparately()
                """
                    .trimIndent()
            )
        val producerRuntime = rootDir.resolve("producer/solutions/runtime/runtime.msd")
        val producerBuild = rootDir.resolve("producer/solutions/build/build.msd")
        val consumerBuild = rootDir.resolve("consumer/solutions/build/build.msd")
        writeSolution(
            producerBuild,
            "producer-build",
            "runtime",
            withModels = true,
            listedModulePath = "../../solutions/runtime/runtime.msd",
            listedModuleId = "runtime",
        )
        writeSolution(producerRuntime, "runtime")
        // The build project in the build model lists the runtime solution, so the producer publishes it.
        writeBuildModel(rootDir.resolve("producer/solutions/build/models/build.mps"), "solutions/runtime/runtime.msd")
        writeSolution(consumerBuild, "consumer-build", "producer-build", listedModulePath = null, listedModuleId = null)

        runner(rootDir, ":consumer:generateBuildScripts", "--dry-run", "--configuration-cache").build()
        val reused = runner(rootDir, ":consumer:generateBuildScripts", "--dry-run", "--configuration-cache").build()
        assertThat(reused.output, containsString("Reusing configuration cache."))

        writeSolution(producerRuntime, "runtime", "jdk")
        val edited = runner(rootDir, ":consumer:generateBuildScripts", "--dry-run", "--configuration-cache").build()
        assertThat(edited.output, containsString("runtime.msd.deps.json' has changed"))
    }

    @Test
    fun `editing a build solution deps file invalidates the configuration cache of a project that makes modules separately`(
        @TempDir projectDir: File
    ) {
        writeMpsJsonProjectThatMakesModulesSeparately(projectDir)

        runner(projectDir, "generateMain", "--dry-run", "--configuration-cache").build()
        val reused = runner(projectDir, "generateMain", "--dry-run", "--configuration-cache").build()
        assertThat(reused.output, containsString("Reusing configuration cache."))

        val buildDeps =
            projectDir.resolve(
                "solutions/com.specificlanguages.json.build/com.specificlanguages.json.build.msd.deps.json"
            )
        buildDeps.appendText("\n")
        val edited = runner(projectDir, "generateMain", "--dry-run", "--configuration-cache").build()
        assertThat(edited.output, containsString("com.specificlanguages.json.build.msd.deps.json' has changed"))
    }

    @Test
    fun `editing a model keeps the configuration cache while editing its deps file invalidates it`(
        @TempDir projectDir: File
    ) {
        writeMpsJsonProjectThatMakesModulesSeparately(projectDir)
        runner(projectDir, "generateMain", "--dry-run", "--configuration-cache").build()

        val model =
            projectDir.resolve("languages/com.specificlanguages.json/models/com.specificlanguages.json.editor.mps")
        model.appendText("\n")
        val bodyEdited = runner(projectDir, "generateMain", "--dry-run", "--configuration-cache").build()
        assertThat(bodyEdited.output, containsString("Reusing configuration cache."))

        val langDeps =
            projectDir.resolve("languages/com.specificlanguages.json/com.specificlanguages.json.mpl.deps.json")
        langDeps.appendText("\n")
        val depsEdited = runner(projectDir, "generateMain", "--dry-run", "--configuration-cache").build()
        assertThat(depsEdited.output, containsString("com.specificlanguages.json.mpl.deps.json' has changed"))
    }

    @Test
    fun `generate works with the configuration cache and Isolated Projects without makeModulesSeparately`(
        @TempDir projectDir: File
    ) {
        writeGenerateProject(
            projectDir,
            buildSolutionDescriptor = "solutions/build/build.msd",
            makeModulesSeparately = false,
        )
        writeSolution(projectDir.resolve("solutions/build/build.msd"), "build")

        assertGenerateDryRunReusesCache(
            projectDir,
            expectedTasks =
                listOf(
                    ":generateBuildScripts",
                    ":antGenerateMain",
                    ":generateMain",
                    ":antGenerateInternal",
                    ":generateInternal",
                    ":antGenerateTests",
                    ":generateTests",
                    ":generate",
                ),
            excludedTasks = listOf(":assembleInternal", ":zip", ":checkTests", ":test"),
        )
    }

    @Test
    fun `generate works with the configuration cache and Isolated Projects when making modules separately`(
        @TempDir projectDir: File
    ) {
        val modules = TestModules(projectDir)
        val mainSol = modules.solution("mainSol")
        val internalSol = modules.solution("internalSol")
        val testSol = modules.solution("testSol", dependencies = listOf("mainSol"))
        val buildSolution =
            modules.buildSolution(
                buildProjects =
                    mapOf(
                        "main" to listOf(mainSol),
                        "internal" to listOf(internalSol),
                        "tests" to listOf(testSol),
                    )
            )
        writeGenerateProject(
            projectDir,
            buildSolutionDescriptor = buildSolution.relativeTo(projectDir).invariantSeparatorsPath,
            makeModulesSeparately = true,
        )

        assertGenerateDryRunReusesCache(
            projectDir,
            expectedTasks =
                listOf(
                    ":generateBuildScripts",
                    ":make_mainSol",
                    ":make_internalSol",
                    ":make_testSol",
                    ":generateMain",
                    ":generateInternal",
                    ":generateTests",
                    ":generate",
                ),
            excludedTasks =
                listOf(
                    ":antGenerateMain",
                    ":antGenerateInternal",
                    ":antGenerateTests",
                    ":assembleMain",
                    ":assembleInternal",
                    ":checkTests",
                    ":zip",
                ),
        )
    }

    private fun writeGenerateProject(
        projectDir: File,
        buildSolutionDescriptor: String,
        makeModulesSeparately: Boolean,
    ) {
        projectDir.resolve("settings.gradle.kts").writeText("""rootProject.name = "generate-test"""")
        val optInBlock = if (makeModulesSeparately) "\nmps { makeModulesSeparately() }" else ""
        projectDir
            .resolve("build.gradle.kts")
            .writeText(
                """
                import com.specificlanguages.mps.MainBuild
                import com.specificlanguages.mps.TestBuild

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
                }

                mps.builds {
                    val main = create<MainBuild>("main") {
                        buildSolutionDescriptor = file("$buildSolutionDescriptor")
                        antBuildScript = layout.projectDirectory.file("main.xml")
                        artifactsDirectory = layout.buildDirectory.dir("artifacts/main")
                    }
                    create<MainBuild>("internal") {
                        published = false
                        buildSolutionDescriptor = file("$buildSolutionDescriptor")
                        antBuildScript = layout.projectDirectory.file("internal.xml")
                        artifactsDirectory = layout.buildDirectory.dir("artifacts/internal")
                    }
                    create<TestBuild>("tests") {
                        dependsOn(main)
                        buildSolutionDescriptor = file("$buildSolutionDescriptor")
                        antBuildScript = layout.projectDirectory.file("tests.xml")
                        artifactsDirectory = layout.buildDirectory.dir("artifacts/tests")
                    }
                }
                $optInBlock
                """
                    .trimIndent()
            )
    }

    private fun assertGenerateDryRunReusesCache(
        projectDir: File,
        expectedTasks: List<String>,
        excludedTasks: List<String>,
    ) {
        val first =
            runner(
                    projectDir,
                    "generate",
                    "--dry-run",
                    "-Dorg.gradle.unsafe.isolated-projects=true",
                    "--configuration-cache",
                )
                .build()
        for (task in expectedTasks) {
            assertThat(first.output, containsString("$task SKIPPED"))
        }
        for (task in excludedTasks) {
            assertThat(first.output, not(containsString("$task SKIPPED")))
        }

        val second =
            runner(
                    projectDir,
                    "generate",
                    "--dry-run",
                    "-Dorg.gradle.unsafe.isolated-projects=true",
                    "--configuration-cache",
                )
                .build()
        assertThat(second.output, containsString("Reusing configuration cache."))
    }

    /** Copies the `mps-json` test project into [projectDir] with a build script that makes its modules separately. */
    private fun writeMpsJsonProjectThatMakesModulesSeparately(projectDir: File) {
        File("etc/test-projects/mps-json").copyRecursively(projectDir)
        projectDir.resolve("settings.gradle.kts").writeText("")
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
                    // Not resolved from a repository: no make task runs.
                    mpsMakeWorker(files())
                }

                mps {
                    mpsHome = layout.projectDirectory.dir("fake-mps")
                    javaLauncher = javaToolchains.launcherFor { }
                }

                mps.builds {
                    create<MainBuild>("main") {
                        buildSolutionDescriptor =
                            file("solutions/com.specificlanguages.json.build/com.specificlanguages.json.build.msd")
                        antBuildScript = layout.projectDirectory.file("build.xml")
                        artifactsDirectory = layout.buildDirectory.dir("artifacts")
                    }
                }

                mps { makeModulesSeparately() }
                """
                    .trimIndent()
            )
    }

    /** Writes a solution descriptor whose module ID is its [name], with module dependencies on [dependencies]. */
    /** Writes a solution; with [withModels], its models are in its `models` directory. */
    private fun writeSolution(
        descriptor: File,
        name: String,
        vararg dependencies: String,
        withModels: Boolean = false,
        listedModulePath: String? = null,
        listedModuleId: String? = null,
    ) {
        descriptor.parentFile.mkdirs()
        val models =
            if (!withModels) ""
            else
                """<models><modelRoot contentPath="${'$'}{module}" type="default">""" +
                    """<sourceRoot location="models" /></modelRoot></models>"""
        descriptor.writeText(
            """
            <?xml version="1.0" encoding="UTF-8"?>
            <solution name="$name" uuid="$name">
              $models
              <dependencies>
                ${dependencies.joinToString("") { "<dependency>$it($it)</dependency>" }}
              </dependencies>
            </solution>
            """
                .trimIndent()
        )
        val depIds = dependencies.map { com.specificlanguages.mps.deps.ModuleId(it) }
        val depsMap =
            if (depIds.isEmpty()) emptyMap()
            else mapOf(com.specificlanguages.mps.deps.ModuleDeps.SCOPE_DEFAULT to depIds)
        val buildProjects =
            if (listedModulePath != null && listedModuleId != null) {
                listOf(
                    com.specificlanguages.mps.deps.BuildProjectDeps(
                        com.specificlanguages.mps.deps.NodeReference("r:build", "bp-1"),
                        "build",
                        "../../build.xml",
                        false,
                        emptyList(),
                        null,
                        null,
                        emptyMap(),
                        listOf(
                            com.specificlanguages.mps.deps.ListedModuleDeps(
                                com.specificlanguages.mps.deps.ModuleId(listedModuleId),
                                listedModuleId,
                                com.specificlanguages.mps.deps.ListedModuleKind.SOLUTION,
                                com.specificlanguages.mps.deps.PathSpec.Relative(listedModulePath),
                                emptyList(),
                            )
                        ),
                    )
                )
            } else if (name.endsWith("-build")) {
                listOf(
                    com.specificlanguages.mps.deps.BuildProjectDeps(
                        com.specificlanguages.mps.deps.NodeReference("r:$name", "bp-1"),
                        "main",
                        "../../build.xml",
                        false,
                        emptyList(),
                        null,
                        null,
                        emptyMap(),
                        emptyList(),
                    )
                )
            } else {
                emptyList()
            }
        com.specificlanguages.mps.deps.ModuleDepsJson.write(
            com.specificlanguages.mps.deps.ModuleDepsFile.depsFileFor(descriptor.toPath()),
            com.specificlanguages.mps.deps.ModuleDepsFile.v1(
                listOf(
                    com.specificlanguages.mps.deps.SolutionDeps(
                        name,
                        com.specificlanguages.mps.deps.ModuleId(name),
                        true,
                        if (withModels) listOf(com.specificlanguages.mps.deps.PathSpec.Relative("models"))
                        else emptyList(),
                        com.specificlanguages.mps.deps.PathSpec.Relative("source_gen"),
                        listOf(
                            com.specificlanguages.mps.deps.PathSpec.Relative("classes_gen"),
                            com.specificlanguages.mps.deps.PathSpec.Relative("source_gen"),
                            com.specificlanguages.mps.deps.PathSpec.Relative("source_gen.caches"),
                        ),
                        depsMap,
                        emptyList(),
                        emptyList(),
                        emptyList(),
                        buildProjects,
                    )
                )
            ),
        )
    }

    /**
     * Writes a build model at [model], in the `models` directory of a build solution two directories below the project
     * directory, with an MPS build project that generates `build.xml` and lists the solution [descriptor], a path
     * relative to the project directory. The ID of the solution is its name.
     */
    private fun writeBuildModel(model: File, descriptor: String) {
        val name = descriptor.substringAfterLast('/').substringBefore('.')
        model.parentFile.mkdirs()
        model.writeText(
            buildModelXml(
                modelName = "build",
                mpsBuildProjects =
                    listOf(
                        BuildModelXml.MpsBuildProject(
                            name = "build",
                            baseDirectory = "../..",
                            antBuildScript = "build.xml",
                            modules =
                                listOf(
                                    BuildModelXml.ListedModule(
                                        id = name,
                                        name = name,
                                        kind = BuildModelXml.ListedModule.Kind.SOLUTION,
                                        descriptorPath = descriptor,
                                    )
                                ),
                        )
                    ),
            )
        )
    }
}
