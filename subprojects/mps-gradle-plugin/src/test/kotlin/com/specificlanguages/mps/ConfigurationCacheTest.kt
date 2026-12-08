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
        writeSolution(rootDir.resolve("producer/solutions/build/build.msd"), "producer-build", "runtime")
        writeSolution(producerRuntime, "runtime")
        rootDir
            .resolve("producer/.mps/modules.xml")
            .writeText(
                """
                <project version="4">
                  <component name="MPSProject">
                    <projectModules>
                      <modulePath path="${'$'}PROJECT_DIR${'$'}/solutions/build/build.msd" />
                      <modulePath path="${'$'}PROJECT_DIR${'$'}/solutions/runtime/runtime.msd" />
                    </projectModules>
                  </component>
                </project>
                """
                    .trimIndent()
            )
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

        runner(projectDir, "generateMain", "--dry-run").build()
        val reused = runner(projectDir, "generateMain", "--dry-run").build()
        assertThat(reused.output, containsString("Reusing configuration cache."))

        val buildModel =
            projectDir.resolve("solutions/com.specificlanguages.json.build/models/com.specificlanguages.json.build.mps")
        buildModel.appendText("\n")
        val edited = runner(projectDir, "generateMain", "--dry-run").build()
        assertThat(edited.output, containsString("com.specificlanguages.json.build.mps' has changed"))
    }

    /** Writes a solution descriptor whose module ID is its [name], with module dependencies on [dependencies]. */
    private fun writeSolution(descriptor: File, name: String, vararg dependencies: String) {
        descriptor.parentFile.mkdirs()
        descriptor.writeText(
            """
            <?xml version="1.0" encoding="UTF-8"?>
            <solution name="$name" uuid="$name">
              <dependencies>
                ${dependencies.joinToString("") { "<dependency>$it($it)</dependency>" }}
              </dependencies>
            </solution>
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
