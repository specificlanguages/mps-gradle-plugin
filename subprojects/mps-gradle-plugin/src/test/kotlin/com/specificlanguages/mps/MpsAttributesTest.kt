package com.specificlanguages.mps

import com.specificlanguages.mps.internal.make.TestModules
import java.io.File
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.hasItems
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class MpsAttributesTest {

    @Test
    fun `exposes contents attribute and values`() {
        assertThat(MpsAttributes.CONTENTS.name, equalTo("com.specificlanguages.mps.contents"))
        assertThat(MpsAttributes.CONTENTS.type, equalTo(String::class.java))
        assertThat(MpsAttributes.CONTENTS_ARTIFACTS, equalTo("artifacts"))
        assertThat(MpsAttributes.CONTENTS_BUILD_SOLUTIONS, equalTo("build-solutions"))
    }

    @Test
    fun `Kotlin and Groovy consumers select MPS variants using MpsAttributes`(@TempDir projectDir: File) {
        projectDir
            .resolve("settings.gradle.kts")
            .writeText("""include("producer", "kotlinConsumer", "groovyConsumer")""")

        val producerDir = projectDir.resolve("producer")
        val producerModules = TestModules(producerDir)
        val lib = producerModules.solution("lib")
        val buildSol = producerModules.buildSolution("producer", buildProjects = mapOf("lib" to listOf(lib)))
        val buildSolPath = buildSol.relativeTo(producerDir).invariantSeparatorsPath
        producerDir
            .resolve("build.gradle.kts")
            .writeText(
                """
                import com.specificlanguages.mps.MainBuild

                plugins {
                    id("com.specificlanguages.mps")
                }

                mps.mpsHome = layout.projectDirectory.dir("fake-mps")

                mps.builds {
                    create<MainBuild>("lib") {
                        buildSolutionDescriptor = file("$buildSolPath")
                        antBuildScript = file("lib.xml")
                        artifactsDirectory = layout.buildDirectory.dir("artifacts/lib")
                    }
                }

                mps.makeModulesSeparately()
                """
                    .trimIndent()
            )

        projectDir.resolve("kotlinConsumer").mkdirs()
        projectDir
            .resolve("kotlinConsumer/build.gradle.kts")
            .writeText(
                """
                import com.specificlanguages.mps.MpsAttributes

                plugins {
                    id("com.specificlanguages.mps")
                }

                mps.mpsHome = layout.projectDirectory.dir("fake-mps")

                val incoming = configurations.create("incoming")
                dependencies {
                    incoming(project(":producer"))
                }

                tasks.register("printSelections") {
                    val artifactDirs = incoming.incoming.artifactView {
                        attributes {
                            attribute(MpsAttributes.CONTENTS, MpsAttributes.CONTENTS_ARTIFACTS)
                            attribute(ArtifactTypeDefinition.ARTIFACT_TYPE_ATTRIBUTE, ArtifactTypeDefinition.DIRECTORY_TYPE)
                        }
                    }.files
                    val buildSolutions = incoming.incoming.artifactView {
                        attributes {
                            attribute(MpsAttributes.CONTENTS, MpsAttributes.CONTENTS_BUILD_SOLUTIONS)
                        }
                    }.files
                    val root = rootDir
                    doLast {
                        println("kt.dirs=" + artifactDirs.files.map { it.relativeTo(root).invariantSeparatorsPath }.sorted())
                        println("kt.buildSol=" + buildSolutions.files.map { it.relativeTo(root).invariantSeparatorsPath }.sorted())
                    }
                }
                """
                    .trimIndent()
            )

        projectDir.resolve("groovyConsumer").mkdirs()
        projectDir
            .resolve("groovyConsumer/build.gradle")
            .writeText(
                """
                import com.specificlanguages.mps.MpsAttributes
                import org.gradle.api.artifacts.type.ArtifactTypeDefinition

                plugins {
                    id 'com.specificlanguages.mps'
                }

                mps.mpsHome = layout.projectDirectory.dir('fake-mps')

                configurations {
                    incoming
                }
                dependencies {
                    incoming project(':producer')
                }

                tasks.register('printSelections') {
                    def artifactDirs = configurations.incoming.incoming.artifactView {
                        attributes {
                            attribute(MpsAttributes.CONTENTS, MpsAttributes.CONTENTS_ARTIFACTS)
                            attribute(ArtifactTypeDefinition.ARTIFACT_TYPE_ATTRIBUTE, ArtifactTypeDefinition.DIRECTORY_TYPE)
                        }
                    }.files
                    def buildSolutions = configurations.incoming.incoming.artifactView {
                        attributes {
                            attribute(MpsAttributes.CONTENTS, MpsAttributes.CONTENTS_BUILD_SOLUTIONS)
                        }
                    }.files
                    def rootPath = rootDir.toPath()
                    doLast {
                        println 'groovy.dirs=' + artifactDirs.files.collect { rootPath.relativize(it.toPath()).toString().replace('\\', '/') }.sort()
                        println 'groovy.buildSol=' + buildSolutions.files.collect { rootPath.relativize(it.toPath()).toString().replace('\\', '/') }.sort()
                    }
                }
                """
                    .trimIndent()
            )

        val output =
            runner(
                    projectDir,
                    ":kotlinConsumer:printSelections",
                    ":groovyConsumer:printSelections",
                    "-x",
                    ":producer:assembleLib",
                )
                .build()
                .output
                .lines()

        assertThat(
            output,
            hasItems(
                "kt.dirs=[producer/build/artifacts/lib]",
                "kt.buildSol=[producer/producer/models, producer/producer/producer.msd]",
                "groovy.dirs=[producer/build/artifacts/lib]",
                "groovy.buildSol=[producer/producer/models, producer/producer/producer.msd]",
            ),
        )
    }
}
