package com.specificlanguages.mps

import java.io.File
import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class BundledDependencyTest {

    @Test
    fun `Kotlin DSL supports dependency(project) in bundledDependencies`(@TempDir rootDir: File) {
        rootDir
            .resolve("settings.gradle.kts")
            .writeText(
                """
                rootProject.name = "bundled-project-dep-kotlin"
                include(":helper", ":app")
                """
                    .trimIndent()
            )

        val helperDir = rootDir.resolve("helper").apply { mkdirs() }
        helperDir
            .resolve("build.gradle.kts")
            .writeText(
                """
                plugins {
                    `java-library`
                }

                version = "1.2.3"
                """
                    .trimIndent()
            )
        helperDir
            .resolve("src/main/java/example/Helper.java")
            .apply { parentFile.mkdirs() }
            .writeText("package example; public class Helper {}")

        val appDir = rootDir.resolve("app").apply { mkdirs() }
        appDir
            .resolve("build.gradle.kts")
            .writeText(
                """
                import org.gradle.api.attributes.Usage

                plugins {
                    id("com.specificlanguages.mps")
                }

                mps {
                    bundledDependencies {
                        create("helper") {
                            destinationDir = layout.projectDirectory.dir("solutions/example/lib")
                            configuration {
                                attributes {
                                    attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.JAVA_RUNTIME))
                                }
                            }
                            dependency(project(":helper"))
                        }
                    }
                }
                """
                    .trimIndent()
            )

        val result = runner(rootDir, ":app:resolveHelper", "--warning-mode=fail").build()
        assertEquals(TaskOutcome.SUCCESS, result.task(":helper:jar")?.outcome)
        assertEquals(TaskOutcome.SUCCESS, result.task(":app:resolveHelper")?.outcome)
        val copied = appDir.resolve("solutions/example/lib/helper-1.2.3.jar")
        assertTrue(copied.isFile, "Expected $copied to exist")
    }

    @Test
    fun `Groovy DSL supports dependency(project) in bundledDependencies`(@TempDir rootDir: File) {
        rootDir
            .resolve("settings.gradle")
            .writeText(
                """
                rootProject.name = 'bundled-project-dep-groovy'
                include ':helper', ':app'
                """
                    .trimIndent()
            )

        val helperDir = rootDir.resolve("helper").apply { mkdirs() }
        helperDir
            .resolve("build.gradle")
            .writeText(
                """
                plugins {
                    id 'java-library'
                }

                version = '1.2.3'
                """
                    .trimIndent()
            )
        helperDir
            .resolve("src/main/java/example/Helper.java")
            .apply { parentFile.mkdirs() }
            .writeText("package example; public class Helper {}")

        val appDir = rootDir.resolve("app").apply { mkdirs() }
        appDir
            .resolve("build.gradle")
            .writeText(
                """
                import org.gradle.api.attributes.Usage

                plugins {
                    id 'com.specificlanguages.mps'
                }

                mps {
                    bundledDependencies {
                        helper {
                            destinationDir = layout.projectDirectory.dir('solutions/example/lib')
                            configuration.configure {
                                attributes {
                                    attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage, Usage.JAVA_RUNTIME))
                                }
                            }
                            dependency(project(':helper'))
                        }
                    }
                }
                """
                    .trimIndent()
            )

        val result = runner(rootDir, ":app:resolveHelper", "--warning-mode=fail").build()
        assertEquals(TaskOutcome.SUCCESS, result.task(":helper:jar")?.outcome)
        assertEquals(TaskOutcome.SUCCESS, result.task(":app:resolveHelper")?.outcome)
        val copied = appDir.resolve("solutions/example/lib/helper-1.2.3.jar")
        assertTrue(copied.isFile, "Expected $copied to exist")
    }

    private fun runner(projectDir: File, vararg arguments: String): GradleRunner =
        GradleRunner.create().withProjectDir(projectDir).withPluginClasspath().withArguments(*arguments)
}
