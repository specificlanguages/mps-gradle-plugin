package com.specificlanguages.mps

import java.io.File
import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.containsString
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

                mpsBuilds {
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

        val first = runner(projectDir, "clean").build()
        assertEquals(TaskOutcome.SUCCESS, first.task(":cleanMpsGenerated")?.outcome)
        generatedDirs.forEach { assertFalse(it.exists(), "$it should be deleted") }
        assertTrue(source.exists(), "$source should be kept")

        createGeneratedDirs()

        val second = runner(projectDir, "clean").build()
        assertThat(second.output, containsString("Reusing configuration cache."))
        generatedDirs.forEach { assertFalse(it.exists(), "$it should be deleted") }
    }

    @Test
    fun `RunAnt runs after clean in the same build`(@TempDir projectDir: File) {
        projectDir
            .resolve("settings.gradle.kts")
            .writeText(
                """
                rootProject.name = "run-ant-test"

                dependencyResolutionManagement {
                    repositories {
                        mavenCentral()
                    }
                }
                """
                    .trimIndent()
            )
        projectDir
            .resolve("build.gradle.kts")
            .writeText(
                """
                import com.specificlanguages.mps.RunAnt

                plugins {
                    `java-base`
                    id("com.specificlanguages.mps")
                }

                val antLibraries = configurations.create("antLibraries")

                dependencies {
                    antLibraries("org.apache.ant:ant-launcher:1.10.15")
                    antLibraries("org.apache.ant:ant:1.10.15")
                }

                mpsDefaults {
                    mpsHome = layout.projectDirectory.dir("fake-mps")
                    javaLauncher = javaToolchains.launcherFor { }
                    antClasspath.from(antLibraries)
                }

                tasks.register<RunAnt>("runAnt") {
                    buildFile = layout.projectDirectory.file("build.xml")
                    targets = listOf("hello")
                }
                """
                    .trimIndent()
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
        runner(projectDir, "runAnt").build()

        val result = runner(projectDir, "clean", "runAnt").build()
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

                mpsBuilds {
                    create<MainBuild>("main") {
                        buildSolutionDescriptor = file("solutions/build/build.msd")
                        buildFile = layout.projectDirectory.file("build.xml")
                        buildArtifactsDirectory = layout.buildDirectory.dir("artifacts")
                    }
                }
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

                mpsDefaults {
                    mpsHome = layout.projectDirectory.dir("fake-mps")
                    javaLauncher = javaToolchains.launcherFor { }
                }

                mpsBuilds {
                    create<MainBuild>("main") {
                        buildSolutionDescriptor = file("solutions/build/build.msd")
                        buildFile = layout.projectDirectory.file("build.xml")
                        buildArtifactsDirectory = layout.buildDirectory.dir("artifacts")
                    }
                }
                """
                    .trimIndent()
            )
        val producerRuntime = rootDir.resolve("producer/solutions/runtime/runtime.msd")
        writeSolution(
            rootDir.resolve("producer/solutions/build/build.msd"),
            "producer-build",
            "runtime",
            withModels = true,
        )
        writeSolution(producerRuntime, "runtime")
        // The build project in the build model lists the runtime solution, so the producer publishes it.
        writeBuildModel(rootDir.resolve("producer/solutions/build/models/build.mps"), "solutions/runtime/runtime.msd")
        writeSolution(rootDir.resolve("consumer/solutions/build/build.msd"), "consumer-build", "producer-build")

        runner(rootDir, ":consumer:generateBuildScripts", "--dry-run").build()
        val reused = runner(rootDir, ":consumer:generateBuildScripts", "--dry-run").build()
        assertThat(reused.output, containsString("Reusing configuration cache."))

        writeSolution(producerRuntime, "runtime", "jdk")
        val edited = runner(rootDir, ":consumer:generateBuildScripts", "--dry-run").build()
        assertThat(edited.output, containsString("runtime.msd' has changed"))
    }

    @Test
    fun `editing a build model invalidates the configuration cache of a project that makes modules separately`(
        @TempDir projectDir: File
    ) {
        writeMpsJsonProjectThatMakesModulesSeparately(projectDir)

        runner(projectDir, "generateMain", "--dry-run").build()
        val reused = runner(projectDir, "generateMain", "--dry-run").build()
        assertThat(reused.output, containsString("Reusing configuration cache."))

        val buildModel =
            projectDir.resolve("solutions/com.specificlanguages.json.build/models/com.specificlanguages.json.build.mps")
        buildModel.appendText("\n")
        val edited = runner(projectDir, "generateMain", "--dry-run").build()
        assertThat(edited.output, containsString("com.specificlanguages.json.build.mps' has changed"))
    }

    @Test
    fun `editing a model keeps the configuration cache unless the edit changes the languages or devkits that the model uses`(
        @TempDir projectDir: File
    ) {
        writeMpsJsonProjectThatMakesModulesSeparately(projectDir)
        runner(projectDir, "generateMain", "--dry-run").build()

        val model =
            projectDir.resolve("languages/com.specificlanguages.json/models/com.specificlanguages.json.editor.mps")
        model.appendText("\n")
        val bodyEdited = runner(projectDir, "generateMain", "--dry-run").build()
        assertThat(bodyEdited.output, containsString("Reusing configuration cache."))

        model.writeText(
            model
                .readText()
                .replaceFirst(
                    "<languages>",
                    """<languages><use id="00000000-0000-0000-0000-000000000001" name="other" version="0" />""",
                )
        )
        val importAdded = runner(projectDir, "generateMain", "--dry-run").build()
        assertThat(importAdded.output, containsString("'ModelLanguagesSource' has changed"))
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

                mpsDefaults {
                    mpsHome = layout.projectDirectory.dir("fake-mps")
                    javaLauncher = javaToolchains.launcherFor { }
                }

                mpsBuilds {
                    create<MainBuild>("main") {
                        buildSolutionDescriptor =
                            file("solutions/com.specificlanguages.json.build/com.specificlanguages.json.build.msd")
                        buildFile = layout.projectDirectory.file("build.xml")
                        buildArtifactsDirectory = layout.buildDirectory.dir("artifacts")
                    }
                }

                mpsDefaults { makeModulesSeparately() }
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
    }

    /**
     * Writes a build model at [model], in the `models` directory of a build solution two directories below the project
     * directory, with an MPS build project that generates `build.xml` and lists the solution [descriptor], a path
     * relative to the project directory. The ID of the solution is its name.
     */
    private fun writeBuildModel(model: File, descriptor: String) {
        val name = descriptor.substringAfterLast('/').substringBefore('.')
        val path =
            descriptor.split('/').withIndex().reversed().fold("") { tail, (index, segment) ->
                val role = if (index == 0) "e" else "g"
                """<node concept="c" id="p$index" role="$role"><property role="f" value="$segment" />$tail</node>"""
            }
        model.parentFile.mkdirs()
        model.writeText(
            """
            <?xml version="1.0" encoding="UTF-8"?>
            <model ref="r:00000000-0000-0000-0000-000000000001(build)">
              <persistence version="9" />
              <registry>
                <language id="798100da-4f0a-421a-b991-71f8c50ce5d2" name="jetbrains.mps.build">
                  <concept id="5617550519002745363" name="BuildProject" index="p">
                    <property id="5204048710541015587" name="internalBaseDirectory" index="ib" />
                    <property id="4915877860348071612" name="fileName" index="fn" />
                    <child id="7389400916848080626" name="parts" index="pa" />
                  </concept>
                  <concept id="5481553824944787378" name="BuildSourceProjectRelativePath" index="b" />
                  <concept id="7321017245476976379" name="BuildRelativePath" index="rp">
                    <child id="7321017245477039051" name="compositePart" index="e" />
                  </concept>
                  <concept id="8618885170173601777" name="BuildCompositePath" index="c">
                    <property id="8618885170173601779" name="head" index="f" />
                    <child id="8618885170173601778" name="tail" index="g" />
                  </concept>
                </language>
                <language id="ceab5195-25ea-4f22-9b92-103b95ca8c0c" name="jetbrains.mps.lang.core">
                  <concept id="1169194658468" name="INamedConcept" index="n">
                    <property id="1169194664001" name="name" index="nn" />
                  </concept>
                </language>
                <language id="0cf935df-4699-4e9c-a132-fa109541cba3" name="jetbrains.mps.build.mps">
                  <concept id="322010710375871467" name="BuildMps_AbstractModule" index="am">
                    <property id="322010710375892619" name="uuid" index="id" />
                    <child id="322010710375956261" name="path" index="ap" />
                  </concept>
                  <concept id="3189788309731840247" name="BuildMps_Solution" index="s" />
                </language>
              </registry>
              <node concept="p" id="n1">
                <property role="nn" value="build" />
                <property role="ib" value="../.." />
                <property role="fn" value="build.xml" />
                <node concept="s" id="n2" role="pa">
                  <property role="nn" value="$name" />
                  <property role="id" value="$name" />
                  <node concept="b" id="n3" role="ap">$path</node>
                </node>
              </node>
            </model>
            """
                .trimIndent()
        )
    }

    private fun runner(projectDir: File, vararg tasks: String): GradleRunner =
        GradleRunner.create()
            .withProjectDir(projectDir)
            .withPluginClasspath()
            .withArguments(*tasks, "--configuration-cache")
}
