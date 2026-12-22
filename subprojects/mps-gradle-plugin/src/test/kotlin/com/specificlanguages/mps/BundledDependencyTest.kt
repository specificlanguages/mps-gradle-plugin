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

        val first = runner(rootDir, ":app:resolveHelper", "--configuration-cache", "--warning-mode=fail").build()
        assertEquals(TaskOutcome.SUCCESS, first.task(":helper:jar")?.outcome)
        assertEquals(TaskOutcome.SUCCESS, first.task(":app:resolveHelper")?.outcome)
        val copied = appDir.resolve("solutions/example/lib/helper-1.2.3.jar")
        assertTrue(copied.isFile, "Expected $copied to exist")

        val second = runner(rootDir, ":app:resolveHelper", "--configuration-cache", "--warning-mode=fail").build()
        assertThat(second.output, containsString("Reusing configuration cache."))
        assertEquals(TaskOutcome.UP_TO_DATE, second.task(":app:resolveHelper")?.outcome)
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

        val first = runner(rootDir, ":app:resolveHelper", "--configuration-cache", "--warning-mode=fail").build()
        assertEquals(TaskOutcome.SUCCESS, first.task(":helper:jar")?.outcome)
        assertEquals(TaskOutcome.SUCCESS, first.task(":app:resolveHelper")?.outcome)
        val copied = appDir.resolve("solutions/example/lib/helper-1.2.3.jar")
        assertTrue(copied.isFile, "Expected $copied to exist")

        val second = runner(rootDir, ":app:resolveHelper", "--configuration-cache", "--warning-mode=fail").build()
        assertThat(second.output, containsString("Reusing configuration cache."))
        assertEquals(TaskOutcome.UP_TO_DATE, second.task(":app:resolveHelper")?.outcome)
    }

    @Test
    fun `resolveTask strips module versions, preserves classifiers, and allows extra sources and renames`(
        @TempDir projectDir: File
    ) {
        val repoDir = projectDir.resolve("maven-repo")
        writeMavenArtifact(repoDir, "com.example", "demo", "1.2.3", "jar", content = "main-jar")
        writeMavenArtifact(repoDir, "com.example", "demo", "1.2.3", "jar", classifier = "linux", content = "linux-jar")
        projectDir.resolve("extra/readme.txt").apply { parentFile.mkdirs() }.writeText("extra-file")
        projectDir.resolve("extra/ignored.txt").writeText("skip-me")

        projectDir.resolve("settings.gradle.kts").writeText("""rootProject.name = "resolve-customization"""")
        projectDir
            .resolve("build.gradle.kts")
            .writeText(
                """
                plugins {
                    id("com.specificlanguages.mps")
                }

                repositories {
                    maven(url = uri("${repoDir.toURI()}"))
                }

                mps {
                    bundledDependencies {
                        create("demo") {
                            destinationDir = layout.projectDirectory.dir("solutions/example/lib")
                            dependency("com.example:demo:1.2.3")
                            dependency("com.example:demo:1.2.3:linux")
                            resolveTask {
                                from(layout.projectDirectory.dir("extra"))
                                exclude("ignored.txt")
                                rename("demo.jar", "custom-demo.jar")
                            }
                        }
                    }
                }
                """
                    .trimIndent()
            )

        val first = runner(projectDir, "resolveDemo", "--configuration-cache", "--warning-mode=fail").build()
        assertEquals(TaskOutcome.SUCCESS, first.task(":resolveDemo")?.outcome)

        val dest = projectDir.resolve("solutions/example/lib")
        assertEquals("main-jar", dest.resolve("custom-demo.jar").readText())
        assertEquals("linux-jar", dest.resolve("demo-linux.jar").readText())
        assertEquals("extra-file", dest.resolve("readme.txt").readText())
        assertFalse(dest.resolve("ignored.txt").exists())

        val second = runner(projectDir, "resolveDemo", "--configuration-cache", "--warning-mode=fail").build()
        assertThat(second.output, containsString("Reusing configuration cache."))
        assertEquals(TaskOutcome.UP_TO_DATE, second.task(":resolveDemo")?.outcome)
    }

    private fun writeMavenArtifact(
        repoDir: File,
        group: String,
        artifact: String,
        version: String,
        extension: String,
        classifier: String? = null,
        content: String,
    ) {
        val dir = repoDir.resolve("${group.replace('.', '/')}/$artifact/$version").apply { mkdirs() }
        val pom = dir.resolve("$artifact-$version.pom")
        if (!pom.exists()) {
            pom.writeText(
                """
                <project xmlns="http://maven.apache.org/POM/4.0.0">
                  <modelVersion>4.0.0</modelVersion>
                  <groupId>$group</groupId>
                  <artifactId>$artifact</artifactId>
                  <version>$version</version>
                </project>
                """
                    .trimIndent()
            )
        }
        val classifierSuffix = if (classifier != null) "-$classifier" else ""
        dir.resolve("$artifact-$version$classifierSuffix.$extension").writeText(content)
    }

    private fun runner(projectDir: File, vararg arguments: String): GradleRunner =
        GradleRunner.create().withProjectDir(projectDir).withPluginClasspath().withArguments(*arguments)
}
