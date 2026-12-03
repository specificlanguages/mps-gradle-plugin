package com.specificlanguages.mps

import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.testfixtures.ProjectBuilder
import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.*
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.Properties
import java.util.zip.ZipFile

class ModuleMakeTest {
    companion object {
        private val TEST_PROJECT_DIR = File("etc/test-projects/mps-json")

        private val CACHE_ROOT = File(
            System.getProperty("test.mps-platform-cache.cacheRoot")
                ?: error("System property 'test.mps-platform-cache.cacheRoot' is not set.")
        )

        private const val LANGUAGE_JAR = "com.specificlanguages.json.jar"
    }

    private fun mpsJsonProject(workDir: File): Project {
        TEST_PROJECT_DIR.copyRecursively(workDir)
        val project = ProjectBuilder.builder().withProjectDir(workDir).build()
        project.plugins.apply("com.specificlanguages.mps")
        project.extensions.getByType(MpsDefaultsExtension::class.java).mpsHome.set(workDir.resolve("fake-mps"))
        @Suppress("UNCHECKED_CAST")
        val mpsBuilds = project.extensions.getByName("mpsBuilds") as org.gradle.api.PolymorphicDomainObjectContainer<MpsBuild>
        mpsBuilds.create("main", MainBuild::class.java) {
            buildSolutionDescriptor.set(workDir.resolve("solutions/com.specificlanguages.json.build/com.specificlanguages.json.build.msd"))
            buildFile.set(workDir.resolve("build.xml"))
            buildArtifactsDirectory.set(project.layout.buildDirectory.dir("artifacts/com.specificlanguages.json"))
        }
        return project
    }

    @Test
    fun `registers one make per module except the build solution`(@TempDir workDir: File) {
        val project = mpsJsonProject(workDir)
        project.extensions.getByType(MpsDefaultsExtension::class.java).makeModulesSeparately()

        val makes = project.tasks.matching { it.group == "mps make" }.map { it.name }.sorted()
        assertEquals(listOf("make_com.specificlanguages.json"), makes)

        val generateDependencies = project.tasks.getByName("generateMain").taskDependencies.getDependencies(null).map { it.name }
        assertThat(generateDependencies, containsInAnyOrder("make_com.specificlanguages.json", "generateBuildScripts"))
    }

    @Test
    fun `fails when called twice or when a build is added afterwards`(@TempDir workDir: File) {
        val project = mpsJsonProject(workDir)
        val mpsDefaults = project.extensions.getByType(MpsDefaultsExtension::class.java)
        mpsDefaults.makeModulesSeparately()

        assertThrows<GradleException> { mpsDefaults.makeModulesSeparately() }

        @Suppress("UNCHECKED_CAST")
        val mpsBuilds = project.extensions.getByName("mpsBuilds") as org.gradle.api.PolymorphicDomainObjectContainer<MpsBuild>
        assertThrows<GradleException> { mpsBuilds.create("other", MainBuild::class.java) }
    }

    @Test
    fun `opted-in build makes modules instead of running Ant generate and packages the same jars`(@TempDir workDir: File) {
        TEST_PROJECT_DIR.copyRecursively(workDir)
        workDir.resolve("gradle.properties").outputStream().use {
            val properties = Properties()
            properties["com.specificlanguages.mps-platform-cache.cacheRoot"] = CACHE_ROOT.absolutePath
            properties.store(it, null)
        }
        workDir.resolve("build.gradle.kts").appendText("\nmpsDefaults { makeModulesSeparately() }\n")

        val result = GradleRunner.create()
            .withProjectDir(workDir)
            .withPluginClasspath()
            .withArguments("assemble")
            .build()

        assertEquals(TaskOutcome.SUCCESS, result.task(":make_com.specificlanguages.json")?.outcome)
        assertNull(result.task(":make_com.specificlanguages.json.build"), "generateBuildScripts generates the build solution")
        assertNull(result.task(":antGenerateMain"), "Ant generate should not run")
        assertEquals(TaskOutcome.SUCCESS, result.task(":assembleMain")?.outcome)

        val languageClasses = workDir.resolve("languages/com.specificlanguages.json/classes_gen")
        assertThat(languageClasses.walkTopDown().count { it.name.endsWith(".class") }, greaterThan(0))

        val zip = workDir.resolve("build/distributions/mps-json-1.0.0-test.zip")
        val languageJarEntries = ZipFile(zip).use { outer ->
            val entry = outer.entries().asSequence().single { it.name.endsWith("/languages/mps-json/$LANGUAGE_JAR") }
            val jar = workDir.resolve("build/tmp/$LANGUAGE_JAR")
            outer.getInputStream(entry).use { input -> jar.outputStream().use { input.copyTo(it) } }
            ZipFile(jar).use { inner -> inner.entries().asSequence().map { it.name }.toList() }
        }
        assertThat(languageJarEntries, hasItem("com/specificlanguages/json/editor/JsonArray_Editor.class"))
    }
    @Test
    fun `module makes are taken from the build cache, also in a copy at another path, until a resource changes`(@TempDir tempDir: File) {
        val buildCache = tempDir.resolve("build-cache")
        fun prepare(projectDir: File) {
            TEST_PROJECT_DIR.copyRecursively(projectDir)
            projectDir.resolve("gradle.properties").outputStream().use {
                val properties = Properties()
                properties["com.specificlanguages.mps-platform-cache.cacheRoot"] = CACHE_ROOT.absolutePath
                properties.store(it, null)
            }
            projectDir.resolve("settings.gradle.kts").appendText(
                "\nbuildCache { local { directory = file(\"${buildCache.invariantSeparatorsPath}\") } }\n"
            )
            projectDir.resolve("build.gradle.kts").appendText("\nmpsDefaults { makeModulesSeparately() }\n")
        }
        fun make(projectDir: File, vararg tasks: String): TaskOutcome? =
            GradleRunner.create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments(*tasks, "generateMain", "--build-cache", "--configuration-cache")
                .build()
                .task(":make_com.specificlanguages.json")?.outcome

        val first = tempDir.resolve("first/mps-json")
        prepare(first)
        assertEquals(TaskOutcome.SUCCESS, make(first))
        val classes = first.resolve("languages/com.specificlanguages.json/classes_gen")
        val madeClasses = classes.walkTopDown().filter { it.isFile }.map { it.relativeTo(classes).path }.toSet()

        assertEquals(TaskOutcome.FROM_CACHE, make(first, "cleanMpsGenerated"))
        assertEquals(madeClasses, classes.walkTopDown().filter { it.isFile }.map { it.relativeTo(classes).path }.toSet())

        val relocated = tempDir.resolve("second/nested/mps-json")
        prepare(relocated)
        assertEquals(TaskOutcome.FROM_CACHE, make(relocated))

        // The build model declares `icons/**` as resources of the language.
        relocated.resolve("languages/com.specificlanguages.json/icons/new.svg").apply { parentFile.mkdirs() }.writeText("<svg/>")
        assertEquals(TaskOutcome.SUCCESS, make(relocated))
    }
}
