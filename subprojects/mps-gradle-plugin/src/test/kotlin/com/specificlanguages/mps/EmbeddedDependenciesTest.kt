package com.specificlanguages.mps

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.gradle.testkit.runner.GradleRunner
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.*
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

/**
 * Project `:a` embeds project `:b` and an external library `com.example:embeddedExt`, and depends on an external
 * library `com.example:apiExt`. Project `:b` depends on an external library `com.example:bExt`.
 */
class EmbeddedDependenciesTest {

    @TempDir lateinit var projectDir: File

    @BeforeEach
    fun setUp() {
        val repoDir = projectDir.resolve("repo")
        for (name in listOf("bExt", "embeddedExt", "apiExt")) {
            writeZip(repoDir.resolve("com/example/$name/1.0/$name-1.0.zip"), "$name/marker.txt")
        }

        projectDir
            .resolve("settings.gradle.kts")
            .writeText(
                """
                include("a", "b")
                """
                    .trimIndent()
            )

        val common =
            """
            repositories {
                maven {
                    url = uri("${repoDir.toURI()}")
                    metadataSources { artifact() }
                }
            }

            // Avoids resolving MPS to compute the dependencies of RunAnt tasks.
            mpsDefaults.mpsHome = layout.projectDirectory.dir("fake-mps")
        """
                .trimIndent()

        projectDir.resolve("b").mkdirs()
        projectDir
            .resolve("b/build.gradle.kts")
            .writeText(
                """
                import com.specificlanguages.mps.MainBuild

                plugins {
                    id("com.specificlanguages.mps")
                }

                $common

                dependencies {
                    api("com.example:bExt:1.0@zip")
                }

                mpsBuilds {
                    create<MainBuild>("bLibs") {
                        buildSolutionDescriptor = file("b.msd")
                        buildArtifactsDirectory = layout.buildDirectory.dir("artifacts/bLibs")
                    }
                }
            """
                    .trimIndent()
            )

        projectDir.resolve("a").mkdirs()
        projectDir
            .resolve("a/build.gradle.kts")
            .writeText(
                """
                import com.specificlanguages.mps.MainBuild

                plugins {
                    id("com.specificlanguages.mps")
                    `maven-publish`
                }

                $common

                group = "com.example"
                version = "1.0"

                dependencies {
                    embedded(project(":b"))
                    embedded("com.example:embeddedExt:1.0@zip")
                    api("com.example:apiExt:1.0@zip")
                }

                mpsBuilds {
                    create<MainBuild>("main") {
                        buildSolutionDescriptor = file("a.msd")
                        buildArtifactsDirectory = layout.buildDirectory.dir("artifacts/main")
                    }
                }

                publishing {
                    publications {
                        create<MavenPublication>("mps") {
                            from(components["mps"])
                        }
                    }
                }
            """
                    .trimIndent()
            )
    }

    @Test
    fun `setup resolves embedded libraries and runs setup of embedded projects`() {
        val result = runner(":a:setup").build()

        assertNotNull(result.task(":b:setup"), ":b:setup should run")
        assertNull(result.task(":b:assembleBLibs"), ":b:assembleBLibs should not run")
        assertThat(
            projectDir.resolve("a/build/dependencies").list()!!.toList(),
            containsInAnyOrder("bExt", "embeddedExt", "apiExt"),
        )
    }

    @Test
    fun `Ant tasks depend on assembling builds of embedded projects`() {
        val lines = runner(":a:generateMain", "--dry-run").build().output.lines()

        assertThat(lines, containsInRelativeOrder(":b:assembleBLibs SKIPPED", ":a:generateMain SKIPPED"))
    }

    @Test
    fun `embedded libraries and their dependencies are not published`() {
        // Building the published zip needs MPS. The metadata task reads the zip, so a stand-in is written instead.
        writeZip(projectDir.resolve("a/build/distributions/a-1.0.zip"), "main/marker.txt")
        runner(":a:generatePomFileForMpsPublication", ":a:generateMetadataFileForMpsPublication", "-x", ":a:zip")
            .build()

        val pom = projectDir.resolve("a/build/publications/mps/pom-default.xml")
        val metadata = projectDir.resolve("a/build/publications/mps/module.json")
        assertTrue(pom.isFile, "POM should be generated")
        assertTrue(metadata.isFile, "Gradle module metadata should be generated")

        for (file in listOf(pom, metadata)) {
            val text = file.readText()
            assertThat(file.name, text, containsString("apiExt"))
            assertThat(file.name, text, not(containsString("embeddedExt")))
            assertThat(file.name, text, not(containsString("bExt")))
            assertThat(file.name, text, not(containsString("\"b\"")))
            assertThat(file.name, text, not(containsString("<artifactId>b</artifactId>")))
        }
    }

    private fun runner(vararg arguments: String): GradleRunner =
        GradleRunner.create().withProjectDir(projectDir).withPluginClasspath().withArguments(*arguments)

    private fun writeZip(file: File, entryName: String) {
        file.parentFile.mkdirs()
        ZipOutputStream(file.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry(entryName))
            zip.write("marker".toByteArray())
            zip.closeEntry()
        }
    }
}
