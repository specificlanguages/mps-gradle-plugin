package com.specificlanguages.mpsplatformcache

import java.io.File
import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class IsolatedProjectsTest {
    @Test
    fun `subprojects extract into the default cache root with isolated projects`(@TempDir projectDir: File) {
        val mpsFixture = projectDir.resolve("fixture/mps").apply { resolve("lib").mkdirs() }
        mpsFixture.resolve("lib/content.txt").writeText("MPS content")
        val jbrFixture = projectDir.resolve("fixture/jbr").apply { mkdirs() }
        jbrFixture.resolve("content.txt").writeText("JBR content")

        val repo = projectDir.resolve("repo")
        writeZip(mpsFixture, createTestModule(repo, "com.jetbrains", "mps", "2099.1").resolve("mps-2099.1.zip"))
        writeTarGz(
            projectDir.resolve("fixture"),
            createTestModule(repo, "com.example", "jbr", "1.0").resolve("jbr-1.0.tgz"),
            includes = "jbr/**",
        )

        projectDir
            .resolve("settings.gradle")
            .writeText(
                """
                rootProject.name = 'isolated-projects-test'
                include 'a', 'b'
                dependencyResolutionManagement { repositories { maven { url = uri('repo') } } }
                """
                    .trimIndent()
            )
        // The default cache root stays under the settings directory when the root project moves its build directory.
        projectDir.resolve("build.gradle").writeText("layout.buildDirectory = layout.projectDirectory.dir('out')")
        for (name in listOf("a", "b")) {
            projectDir.resolve(name).mkdirs()
            projectDir
                .resolve("$name/build.gradle")
                .writeText(
                    """
                    plugins { id 'com.specificlanguages.mps-platform-cache' }
                    configurations { mps; jbr }
                    dependencies {
                        mps 'com.jetbrains:mps:2099.1@zip'
                        jbr 'com.example:jbr:1.0@tgz'
                    }
                    def mpsRoot = mpsPlatformCache.getMpsRoot(configurations.named('mps'))
                    def jbrRoot = mpsPlatformCache.getJbrRoot(configurations.named('jbr'))
                    tasks.register('copyPlatform', Sync) {
                        from(mpsRoot) { into('mps') }
                        from(jbrRoot) { into('jbr') }
                        into(layout.buildDirectory.dir('platform'))
                    }
                    """
                        .trimIndent()
                )
        }

        val result =
            GradleRunner.create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments("copyPlatform", "--isolated-projects", "--offline")
                .build()

        for (name in listOf("a", "b")) {
            assertEquals(TaskOutcome.SUCCESS, result.task(":$name:copyPlatform")?.outcome)
            assertEquals("MPS content", projectDir.resolve("$name/build/platform/mps/lib/content.txt").readText())
            assertEquals("JBR content", projectDir.resolve("$name/build/platform/jbr/content.txt").readText())
        }
        val cacheRoot = projectDir.resolve("build/mps-platform-cache")
        assertEquals("MPS content", cacheRoot.resolve("mps/2099.1/lib/content.txt").readText())
        assertEquals("JBR content", cacheRoot.resolve("jbr-custom/com.example/jbr/1.0/content.txt").readText())
    }
}
