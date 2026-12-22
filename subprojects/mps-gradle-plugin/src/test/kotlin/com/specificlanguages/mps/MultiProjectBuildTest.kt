package com.specificlanguages.mps

import java.io.File
import java.util.Properties
import java.util.zip.ZipFile
import org.gradle.testkit.runner.TaskOutcome
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.*
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

/** Builds `mps-to-json-exporter`, which depends on `mps-json` as a Gradle project dependency, with real MPS. */
class MultiProjectBuildTest {

    companion object {
        private val TEST_PROJECTS_DIR = File("etc/test-projects")

        /** The cache root shared with the outer Gradle build, see [FullBuildTest]. */
        private val CACHE_ROOT =
            File(
                System.getProperty("test.mps-platform-cache.cacheRoot")
                    ?: error(
                        "System property 'test.mps-platform-cache.cacheRoot' is not set. " +
                            "Configure it in subprojects/mps-gradle-plugin/build.gradle.kts."
                    )
            )
    }

    @Test
    fun `dependent project builds against artifacts of its project dependency`(@TempDir workDir: File) {
        TEST_PROJECTS_DIR.copyRecursively(workDir)
        val rootDir = workDir.resolve("multi-project")
        writeGradleProperties(rootDir)

        val setupResult = runner(rootDir, ":mps-to-json-exporter:setup").build()

        assertNotNull(setupResult.task(":mps-json:setup"), "setup of the project dependency should run")
        assertNull(setupResult.task(":mps-json:assembleMain"), "setup should not build the project dependency")
        assertTrue(
            workDir
                .resolve("mps-to-json-exporter/solutions/com.specificlanguages.dependencies/lib/jackson-databind.jar")
                .isFile,
            "setup should resolve bundled dependencies",
        )

        // The build solution of mps-to-json-exporter depends on the build solution of mps-json, which the build
        // solution make task loads from the sources of mps-json. That in turn depends on a solution of the MPS project
        // of mps-json that is not a build solution, which is loaded from its sources too.
        val generateResult = runner(rootDir, ":mps-to-json-exporter:generateBuildScripts").build()

        assertEquals(TaskOutcome.SUCCESS, generateResult.task(":mps-to-json-exporter:generateBuildScripts")?.outcome)
        val dependencyTasks = generateResult.tasks.map { it.path }.filter { it.startsWith(":mps-json:") }
        assertEquals(
            emptyList<String>(),
            dependencyTasks.filterNot { it == ":mps-json:setup" || it.startsWith(":mps-json:resolve") },
            "generating build scripts should not build the project dependency",
        )

        val ownGenerateResult = runner(rootDir, ":mps-json:generateBuildScripts").build()

        assertEquals(TaskOutcome.SUCCESS, ownGenerateResult.task(":mps-json:generateBuildScripts")?.outcome)
        assertFalse(
            workDir.resolve("mps-json/solutions/com.specificlanguages.json.build.common/source_gen").exists(),
            "the solution that the build solution of mps-json depends on should not be made",
        )

        val zipResult = runner(rootDir, ":mps-to-json-exporter:zip").build()

        assertEquals(
            TaskOutcome.SUCCESS,
            zipResult.task(":mps-json:assembleMain")?.outcome,
            "the project dependency should be assembled",
        )
        assertNull(zipResult.task(":mps-json:zip"), "the project dependency should not be packaged")
        // The build model of mps-to-json-exporter uses this location of the mps-json artifacts unless the
        // artifacts.com.specificlanguages.json property overrides it.
        assertFalse(
            workDir.resolve("mps-to-json-exporter/build/dependencies/com.specificlanguages.json").exists(),
            "the project dependency should not be extracted",
        )
        assertEquals(
            TaskOutcome.SUCCESS,
            zipResult.task(":mps-to-json-exporter:assembleMain")?.outcome,
            "the dependent project should be assembled",
        )

        val zipFile = workDir.resolve("mps-to-json-exporter/build/distributions/mps-to-json-exporter-1.0.0-test.zip")
        assertTrue(zipFile.exists(), "ZIP file should be produced at ${zipFile.path}")

        val jarNames =
            ZipFile(zipFile).use { zip ->
                zip.entries()
                    .asSequence()
                    .map { it.name }
                    .filter { it.endsWith(".jar") }
                    .map { it.substringAfterLast("/") }
                    .toSet()
            }

        assertThat(
            "ZIP should contain the model2json language jar",
            jarNames,
            hasItem(containsString("com.specificlanguages.model2json")),
        )
    }

    @Test
    fun `opted-in dependent project builds against opted-in project make tasks cleanly and incrementally`(
        @TempDir workDir: File
    ) {
        TEST_PROJECTS_DIR.copyRecursively(workDir)
        val rootDir = workDir.resolve("multi-project")
        writeGradleProperties(rootDir)
        workDir.resolve("mps-json/build.gradle.kts").appendText("\nmps.makeModulesSeparately()\n")
        workDir.resolve("mps-to-json-exporter/build.gradle.kts").appendText("\nmps.makeModulesSeparately()\n")

        val generateScripts = runner(rootDir, ":mps-to-json-exporter:generateBuildScripts").build()
        assertEquals(TaskOutcome.SUCCESS, generateScripts.task(":mps-to-json-exporter:generateBuildScripts")?.outcome)
        assertEquals(
            TaskOutcome.SUCCESS,
            generateScripts.task(":mps-json:make_com.specificlanguages.json.build.common")?.outcome,
        )
        assertNull(generateScripts.task(":mps-json:make_com.specificlanguages.json"))
        assertNull(generateScripts.task(":mps-json:assembleMain"))

        val generateMainResult = runner(rootDir, ":mps-to-json-exporter:generateMain").build()
        assertEquals(TaskOutcome.SUCCESS, generateMainResult.task(":mps-json:make_com.specificlanguages.json")?.outcome)
        assertEquals(
            TaskOutcome.UP_TO_DATE,
            generateMainResult.task(":mps-json:make_com.specificlanguages.json.build.common")?.outcome,
        )
        assertNull(generateMainResult.task(":mps-json:assembleMain"))
        assertNull(generateMainResult.task(":mps-to-json-exporter:antGenerateMain"))
        assertEquals(
            TaskOutcome.SUCCESS,
            generateMainResult.task(":mps-to-json-exporter:make_com.specificlanguages.model2json.generator")?.outcome,
        )

        workDir
            .resolve("mps-json/languages/com.specificlanguages.json/models/com.specificlanguages.json.editor.mps")
            .appendText("\n")
        val incrementalResult = runner(rootDir, ":mps-to-json-exporter:generateMain").build()
        assertEquals(TaskOutcome.SUCCESS, incrementalResult.task(":mps-json:make_com.specificlanguages.json")?.outcome)
        assertEquals(
            TaskOutcome.SUCCESS,
            incrementalResult.task(":mps-to-json-exporter:make_com.specificlanguages.model2json.generator")?.outcome,
        )
        assertEquals(
            TaskOutcome.SUCCESS,
            incrementalResult
                .task(":mps-to-json-exporter:make_com.specificlanguages.metamodel2jsonschema.generator")
                ?.outcome,
        )
        assertEquals(
            TaskOutcome.UP_TO_DATE,
            incrementalResult.task(":mps-to-json-exporter:make_com.specificlanguages.model2json")?.outcome,
        )
        assertEquals(
            TaskOutcome.UP_TO_DATE,
            incrementalResult.task(":mps-to-json-exporter:make_com.specificlanguages.metamodel2java")?.outcome,
        )
        assertEquals(
            TaskOutcome.UP_TO_DATE,
            incrementalResult.task(":mps-to-json-exporter:generateBuildScripts")?.outcome,
        )
        assertNull(incrementalResult.task(":mps-json:assembleMain"))

        val zipResult = runner(rootDir, ":mps-to-json-exporter:zip").build()
        assertNull(zipResult.task(":mps-json:zip"))
        assertEquals(TaskOutcome.SUCCESS, zipResult.task(":mps-to-json-exporter:assembleMain")?.outcome)
        assertFalse(
            workDir.resolve("mps-to-json-exporter/build/dependencies/com.specificlanguages.json").exists(),
            "the project dependency should not be extracted",
        )

        val zipFile = workDir.resolve("mps-to-json-exporter/build/distributions/mps-to-json-exporter-1.0.0-test.zip")
        val jarNames =
            ZipFile(zipFile).use { zip ->
                zip.entries()
                    .asSequence()
                    .map { it.name }
                    .filter { it.endsWith(".jar") }
                    .map { it.substringAfterLast("/") }
                    .toSet()
            }
        assertThat(jarNames, hasItem(containsString("com.specificlanguages.model2json")))
    }

    @Test
    fun `opted-in dependent project fails in MPS when an external module is not published`(@TempDir workDir: File) {
        TEST_PROJECTS_DIR.copyRecursively(workDir)
        val rootDir = workDir.resolve("multi-project")
        writeGradleProperties(rootDir)
        workDir
            .resolve("mps-json/build.gradle.kts")
            .appendText(
                "\n" +
                    """
                    mps.builds.named<com.specificlanguages.mps.MainBuild>("main") { published = false }
                    mps.makeModulesSeparately()
                    """
                        .trimIndent() +
                    "\n"
            )
        workDir.resolve("mps-to-json-exporter/build.gradle.kts").appendText("\nmps.makeModulesSeparately()\n")
        val exporterLangDescriptor =
            workDir.resolve(
                "mps-to-json-exporter/languages/com.specificlanguages.model2json/com.specificlanguages.model2json.mpl"
            )
        exporterLangDescriptor.writeText(
            exporterLangDescriptor
                .readText()
                .replace(
                    """<dependency reexport="false">f3f42ddf-d692-4c29-90fb-7360196f01ab(com.specificlanguages.json)</dependency>""",
                    """
                    <dependency reexport="false">f3f42ddf-d692-4c29-90fb-7360196f01ab(com.specificlanguages.json)</dependency>
                            <dependency reexport="false">c1111111-1111-1111-1111-111111111111(com.example.missing.solution)</dependency>
                    """
                        .trimIndent(),
                )
        )
        val exporterLangDeps = File("${exporterLangDescriptor.path}.deps.json")
        exporterLangDeps.writeText(
            exporterLangDeps
                .readText()
                .replace(
                    """"f3f42ddf-d692-4c29-90fb-7360196f01ab"""",
                    """"c1111111-1111-1111-1111-111111111111", "f3f42ddf-d692-4c29-90fb-7360196f01ab"""",
                )
        )

        val result =
            runner(rootDir, ":mps-to-json-exporter:make_com.specificlanguages.model2json.generator").buildAndFail()

        assertThat(
            result.output,
            containsString(
                "Required external module com.specificlanguages.json (f3f42ddf-d692-4c29-90fb-7360196f01ab) is not loaded."
            ),
        )
        assertThat(
            result.output,
            containsString(
                "Required external module com.example.missing.solution (c1111111-1111-1111-1111-111111111111) is not loaded."
            ),
        )
    }

    @Test
    fun `opted-in dependent Gradle project builds against non-opted-in Gradle project whose plugin packages its build solution`(
        @TempDir workDir: File
    ) {
        TEST_PROJECTS_DIR.copyRecursively(workDir)
        val rootDir = workDir.resolve("multi-project")
        writeGradleProperties(rootDir)
        workDir.resolve("mps-to-json-exporter/build.gradle.kts").appendText("\nmps.makeModulesSeparately()\n")

        // mps-json is not opted in and packages com.specificlanguages.json.build inside its IDEA plugin,
        // so opted-in generateBuildScripts loads it from mps-json's artifacts directory without loading
        // mps-json's buildSolutions variant as a duplicate source module.
        val generateScripts = runner(rootDir, ":mps-to-json-exporter:generateBuildScripts").build()
        assertEquals(TaskOutcome.SUCCESS, generateScripts.task(":mps-json:assembleMain")?.outcome)
        assertEquals(TaskOutcome.SUCCESS, generateScripts.task(":mps-to-json-exporter:generateBuildScripts")?.outcome)

        // Modifying an existing Ant build script causes generateBuildScripts to overwrite it cleanly without
        // pre-deleting tracked scripts before MPS runs.
        val buildXml = workDir.resolve("mps-to-json-exporter/build.xml")
        val generatedXml = buildXml.readText()
        buildXml.writeText("<project name=\"stale\"/>")
        val regenerated = runner(rootDir, ":mps-to-json-exporter:generateBuildScripts").build()
        assertEquals(TaskOutcome.SUCCESS, regenerated.task(":mps-to-json-exporter:generateBuildScripts")?.outcome)
        assertEquals(generatedXml, buildXml.readText())

        // If the non-opted-in Gradle project does not package its build solution in a plugin, opted-in
        // generateBuildScripts reports the missing external module cleanly.
        workDir
            .resolve("mps-json/build.gradle.kts")
            .appendText(
                "\n" +
                    """
                    tasks.named("assembleMain") {
                        val out = layout.buildDirectory.dir("artifacts/com.specificlanguages.json")
                        setActions(listOf(Action<Task> {
                            val dir = out.get().asFile
                            dir.deleteRecursively()
                            dir.mkdirs()
                        }))
                    }
                    """
                        .trimIndent() +
                    "\n"
            )
        val missingFailure = runner(rootDir, ":mps-to-json-exporter:generateBuildScripts").buildAndFail()
        assertThat(
            missingFailure.output,
            containsString(
                "Required external module com.specificlanguages.json.build (84f0ad52-c7ca-45dd-99c5-9605c96bf808) is not loaded."
            ),
        )
    }

    /**
     * Writes the property through [Properties] rather than as plain text: a Windows path contains backslashes, which
     * are escape characters in a properties file and are dropped when read back.
     */
    private fun writeGradleProperties(projectDir: File) {
        projectDir.resolve("gradle.properties").outputStream().use {
            val gradleProperties = Properties()
            gradleProperties["com.specificlanguages.mps-platform-cache.cacheRoot"] = CACHE_ROOT.absolutePath
            gradleProperties.store(it, null)
        }
    }
}
