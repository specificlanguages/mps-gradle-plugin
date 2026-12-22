package com.specificlanguages.mps

import com.specificlanguages.mps.deps.DevKitDeps
import com.specificlanguages.mps.deps.ModuleDepsFile
import com.specificlanguages.mps.deps.ModuleDepsJson
import com.specificlanguages.mps.deps.ModuleId
import com.specificlanguages.mps.deps.SolutionDeps
import java.io.File
import java.util.Properties
import org.gradle.testkit.runner.TaskOutcome
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.hasItem
import org.hamcrest.Matchers.not
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

/** End-to-end tests for `updateModuleDeps`, `checkModuleDeps`, missing-deps bootstrap, and devkit generation plans. */
class ModuleDepsTasksTest {

    companion object {
        private val TEST_PROJECTS_DIR = File("etc/test-projects")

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
    fun `updateModuleDeps and checkModuleDeps extract and verify deps files for mps-json and mps-to-json-exporter`(
        @TempDir workDir: File
    ) {
        TEST_PROJECTS_DIR.copyRecursively(workDir)
        // Strip any checked-in .deps.json files so we exercise a fresh bootstrap from scratch.
        workDir.walkTopDown().filter { it.name.endsWith(ModuleDepsFile.FILE_SUFFIX) }.forEach(File::delete)

        val rootDir = workDir.resolve("multi-project")
        writeGradleProperties(rootDir)
        workDir.resolve("mps-json/build.gradle.kts").appendText("\nmps.makeModulesSeparately()\n")
        workDir.resolve("mps-to-json-exporter/build.gradle.kts").appendText("\nmps.makeModulesSeparately()\n")

        // Before updateModuleDeps, generateBuildScripts, assemble, and test must all fail with an actionable message
        // while Gradle configuration succeeds.
        for (task in listOf(":mps-json:generateBuildScripts", ":mps-json:assemble", ":mps-json:test")) {
            val missingFailure = runner(rootDir, task).buildAndFail()
            assertThat(
                "Expected $task to report missing deps",
                missingFailure.output,
                containsString("Missing module deps file(s)"),
            )
            assertThat(
                "Expected $task to suggest updateModuleDeps",
                missingFailure.output,
                containsString("updateModuleDeps"),
            )
        }

        // updateModuleDeps and checkModuleDeps run cleanly in the same Gradle invocation even while .deps.json files
        // are missing at configuration time (exercises fresh disposable classloader per MpsEnvironment lifecycle).
        val updateAndCheckResult =
            runner(
                    rootDir,
                    ":mps-json:updateModuleDeps",
                    ":mps-json:checkModuleDeps",
                    ":mps-to-json-exporter:updateModuleDeps",
                    ":mps-to-json-exporter:checkModuleDeps",
                )
                .build()
        assertEquals(TaskOutcome.SUCCESS, updateAndCheckResult.task(":mps-json:updateModuleDeps")?.outcome)
        assertEquals(TaskOutcome.SUCCESS, updateAndCheckResult.task(":mps-json:checkModuleDeps")?.outcome)
        assertEquals(TaskOutcome.SUCCESS, updateAndCheckResult.task(":mps-to-json-exporter:updateModuleDeps")?.outcome)
        assertEquals(TaskOutcome.SUCCESS, updateAndCheckResult.task(":mps-to-json-exporter:checkModuleDeps")?.outcome)

        val jsonBuildDepsFile =
            workDir.resolve(
                "mps-json/solutions/com.specificlanguages.json.build/com.specificlanguages.json.build.msd.deps.json"
            )
        assertTrue(jsonBuildDepsFile.isFile, "Expected $jsonBuildDepsFile to be written")
        val jsonBuildDeps = ModuleDepsJson.read(jsonBuildDepsFile.toPath())
        val buildSol = jsonBuildDeps.modules().single() as SolutionDeps
        assertEquals("com.specificlanguages.json.build", buildSol.name())
        val jsonBuildProject = buildSol.buildProjects().single { it.name() == "com.specificlanguages.json" }
        assertEquals(emptyList<String>(), jsonBuildProject.unknownConcepts())
        assertTrue(
            jsonBuildProject.buildInputs().isNotEmpty(),
            "Expected extracted buildInputs for com.specificlanguages.json",
        )
        val exporterBuildDepsFile =
            workDir.resolve(
                "mps-to-json-exporter/solutions/com.specificlanguages.mps-to-json-exporter.build/" +
                    "com.specificlanguages.mps-to-json-exporter.build.msd.deps.json"
            )
        val exporterBuildSol = ModuleDepsJson.read(exporterBuildDepsFile.toPath()).modules().single() as SolutionDeps
        val exporterBuildProject =
            exporterBuildSol.buildProjects().single { it.name() == "com.specificlanguages.mps-to-json-exporter" }
        assertEquals(emptyList<String>(), exporterBuildProject.unknownConcepts())
        assertTrue(
            exporterBuildProject.buildInputs().isNotEmpty(),
            "Expected extracted buildInputs for com.specificlanguages.mps-to-json-exporter",
        )

        // Modifying a .deps.json file makes checkModuleDeps fail with a line-level drift report.
        jsonBuildDepsFile.writeText(
            jsonBuildDepsFile.readText().replace("\"com.specificlanguages.json.build\"", "\"stale.name\"")
        )
        val checkDrift = runner(rootDir, ":mps-json:checkModuleDeps").buildAndFail()
        assertThat(checkDrift.output, containsString("Module deps files are out of date"))
        assertThat(checkDrift.output, containsString("com.specificlanguages.json.build.msd.deps.json"))
        assertThat(checkDrift.output, containsString("line "))
        assertThat(checkDrift.output, containsString("""-       "name": "stale.name""""))
        assertThat(checkDrift.output, containsString("""+       "name": "com.specificlanguages.json.build""""))
        assertThat(checkDrift.output, containsString("updateModuleDeps"))
    }

    @Test
    fun `buildsFromBuildSolutions without makeModulesSeparately fails lifecycle tasks when deps are missing`(
        @TempDir workDir: File
    ) {
        TEST_PROJECTS_DIR.copyRecursively(workDir)
        workDir.walkTopDown().filter { it.name.endsWith(ModuleDepsFile.FILE_SUFFIX) }.forEach(File::delete)
        workDir
            .resolve("mps-json/build.gradle.kts")
            .writeText(
                """
                plugins {
                    id("com.specificlanguages.mps")
                }

                repositories {
                    maven("https://artifacts.itemis.cloud/repository/maven-mps/")
                    mavenCentral()
                }

                dependencies {
                    mps("com.jetbrains:mps:2025.1.6")
                    jbr("com.jetbrains.mps:mps-jbr:2025.1.6")
                }

                mps {
                    buildsFromBuildSolutions(
                        file("solutions/com.specificlanguages.json.build/com.specificlanguages.json.build.msd")
                    )
                }
                """
                    .trimIndent()
            )

        val rootDir = workDir.resolve("multi-project")
        writeGradleProperties(rootDir)

        for (task in listOf(":mps-json:generateBuildScripts", ":mps-json:assemble", ":mps-json:test")) {
            val failure = runner(rootDir, task).buildAndFail()
            assertThat(
                "Expected $task to report missing deps",
                failure.output,
                containsString("Missing module deps file(s)"),
            )
            assertThat(
                "Expected $task to suggest updateModuleDeps",
                failure.output,
                containsString("updateModuleDeps"),
            )
        }
    }

    @Test
    fun `updateModuleDeps extracts devkit generation plan dependencies including included plans`(
        @TempDir workDir: File
    ) {
        TEST_PROJECTS_DIR.copyRecursively(workDir)
        val exporterDir = workDir.resolve("mps-to-json-exporter")

        // Add a devkit referencing the existing com.specificlanguages.metamodel2json.genplan.genplan model,
        // which uses IncludePlan to include com.specificlanguages.metamodel2json.genplan.simple.
        val devkitDir = exporterDir.resolve("devkits/test.genplan.devkit").apply { mkdirs() }
        val devkitDescriptor = devkitDir.resolve("test.genplan.devkit.devkit")
        devkitDescriptor.writeText(
            """
            <?xml version="1.0" encoding="UTF-8"?>
            <dev-kit name="test.genplan.devkit" uuid="99999999-1111-2222-3333-444444444444">
              <generation-plan model="r:d4c45340-7034-41c5-b035-7c2da3e6fcda(com.specificlanguages.metamodel2json.genplan.genplan)" />
            </dev-kit>
            """
                .trimIndent()
        )
        val modulesXml = exporterDir.resolve(".mps/modules.xml")
        modulesXml.writeText(
            modulesXml
                .readText()
                .replace(
                    "</projectModules>",
                    """  <modulePath path="${'$'}PROJECT_DIR$/devkits/test.genplan.devkit/test.genplan.devkit.devkit" folder="" />
    </projectModules>""",
                )
        )

        val rootDir = workDir.resolve("multi-project")
        writeGradleProperties(rootDir)

        val updateResult = runner(rootDir, ":mps-to-json-exporter:updateModuleDeps").build()
        assertEquals(TaskOutcome.SUCCESS, updateResult.task(":mps-to-json-exporter:updateModuleDeps")?.outcome)

        val devkitDepsFile = ModuleDepsFile.depsFileFor(devkitDescriptor.toPath()).toFile()
        assertTrue(devkitDepsFile.isFile, "Expected $devkitDepsFile to be generated")
        val devkitDeps = ModuleDepsJson.read(devkitDepsFile.toPath()).modules().single() as DevKitDeps
        val genPlan = devkitDeps.generationPlan()
        assertNotNull(genPlan, "Expected generationPlan to be extracted for devkit")
        assertThat(
            genPlan!!.planModules(),
            hasItem(ModuleId("1a98fe9b-4e07-467b-b9a4-0ac2718239fd")),
        )
        assertTrue(
            genPlan.requiredLanguages().isNotEmpty() || genPlan.requiredGenerators().isNotEmpty(),
            "Expected generation plan to extract required languages or generators from included plan, got: $genPlan",
        )
        assertThat(
            devkitDepsFile.readText(),
            not(containsString(workDir.absolutePath)),
        )
    }

    @Test
    fun `make task fails fast when a model imports a devkit whose generation plan is not loaded`(
        @TempDir workDir: File
    ) {
        TEST_PROJECTS_DIR.copyRecursively(workDir)
        val jsonDir = workDir.resolve("mps-json")
        jsonDir.resolve("build.gradle.kts").appendText("\nmps.makeModulesSeparately()\n")
        val model = jsonDir.resolve("languages/com.specificlanguages.json/models/com.specificlanguages.json.editor.mps")
        // Add an undeclared devkit import to the model WITHOUT updating .deps.json so it is missing from modulesToLoad.
        model.writeText(
            model
                .readText()
                .replaceFirst(
                    "<languages>",
                    """<languages><devkit ref="deadbeef-1111-2222-3333-444444444444(missing.custom.devkit)" />""",
                )
        )

        val rootDir = workDir.resolve("multi-project")
        writeGradleProperties(rootDir)

        val failure = runner(rootDir, ":mps-json:make_com.specificlanguages.json").buildAndFail()
        assertThat(failure.output, containsString("missing.custom.devkit"))
        assertThat(failure.output, containsString("updateModuleDeps"))
    }

    /**
     * Exercises `BuildProjectNodeExtractor` and `BuildProjectDetailsExtractor` end-to-end through `updateModuleDeps` on
     * build models copied from JetBrains MPS (`mpsBuild` and `jetbrains.mps.build.sandbox`, Apache-2.0) plus a small
     * `edgeCases.mps` model for `useMakeTask`, `openTestReport` modes, and unknown concepts, comparing the full output
     * against the checked-in golden `.deps.json`.
     */
    @Test
    fun `updateModuleDeps extracts build inputs, test reports, and unknown concepts from real MPS build models`(
        @TempDir workDir: File
    ) {
        val fixtureDir = File("src/test/resources/build-extraction-project")
        val goldenDepsRelPath = "solutions/test.build.extraction/test.build.extraction.msd.deps.json"
        fixtureDir.copyRecursively(workDir)
        val generatedDeps = workDir.resolve(goldenDepsRelPath)
        assertTrue(generatedDeps.delete(), "Expected checked-in golden file $goldenDepsRelPath to exist")

        workDir.resolve("settings.gradle.kts").writeText("rootProject.name = \"build-extraction-test\"\n")
        workDir
            .resolve("build.gradle.kts")
            .writeText(
                """
                plugins {
                    id("com.specificlanguages.mps")
                }

                repositories {
                    maven("https://artifacts.itemis.cloud/repository/maven-mps/")
                    mavenCentral()
                }

                dependencies {
                    mps("com.jetbrains:mps:2025.1.6")
                    jbr("com.jetbrains.mps:mps-jbr:2025.1.6")
                }
                """
                    .trimIndent()
            )
        writeGradleProperties(workDir)

        val updateResult = runner(workDir, "updateModuleDeps").build()
        assertEquals(TaskOutcome.SUCCESS, updateResult.task(":updateModuleDeps")?.outcome)
        assertTrue(generatedDeps.isFile, "Expected $generatedDeps to be generated")
        assertEquals(fixtureDir.resolve(goldenDepsRelPath).readText(), generatedDeps.readText())
    }

    private fun writeGradleProperties(rootDir: File) {
        val properties = Properties()
        properties.setProperty("mps-platform-cache.cacheRoot", CACHE_ROOT.absolutePath)
        rootDir.resolve("gradle.properties").outputStream().use { properties.store(it, null) }
    }
}
