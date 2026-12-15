package com.specificlanguages.mps

import com.specificlanguages.mps.internal.make.TestModules
import java.io.File
import org.gradle.testkit.runner.GradleRunner
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.hasItem
import org.hamcrest.Matchers.`is`
import org.hamcrest.Matchers.not
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class MakeBuildSolutionsCrossProjectTest {
    @TempDir lateinit var projectDir: File

    @Test
    fun `generateBuildScripts loads upstream build-language extensions from opted-in and non-opted-in Gradle projects`() {
        projectDir.resolve("settings.gradle.kts").writeText("""include("opted", "legacy", "app")""")

        val optedModules = TestModules(projectDir.resolve("opted"))
        val rt = optedModules.solution("build-rt")
        val buildLang = optedModules.language("build-lang", runtimes = listOf("build-rt"))
        val unused = optedModules.solution("unused")
        val optedBuild =
            optedModules.buildSolution("opted", buildProjects = mapOf("optedLibs" to listOf(rt, buildLang, unused)))
        projectDir
            .resolve("opted/build.gradle.kts")
            .writeText(
                gradleBuildScript(
                    optedBuild.relativeTo(projectDir.resolve("opted")).invariantSeparatorsPath,
                    "optedLibs",
                    useFakeWorker = true,
                )
            )

        projectDir.resolve("legacy").mkdirs()
        projectDir.resolve("legacy/legacy.msd").writeText("""<solution name="legacy" uuid="legacy-0000" />""")
        projectDir.resolve("legacy/legacyLibs.xml").writeText("<project/>")
        projectDir
            .resolve("legacy/build.gradle.kts")
            .writeText(
                nonOptedInGradleBuildScript(
                    buildName = "legacyLibs",
                    buildSolutionFile = "legacy.msd",
                    artifactFiles =
                        mapOf(
                            "legacy.msd" to """<solution name="legacy" uuid="legacy-0000" />""",
                            "legacy-build-lang.mpl" to
                                """<language namespace="legacy-build-lang" uuid="legacy-build-lang"/>""",
                        ),
                )
            )

        val appModules = TestModules(projectDir.resolve("app"))
        val app = appModules.solution("app")
        val appBuild =
            appModules.buildSolution(
                "app",
                buildProjects = mapOf("main" to listOf(app)),
                dependencies = listOf("legacy-0000"),
                usedLanguages = listOf("build-lang", "legacy-build-lang"),
            )
        projectDir
            .resolve("app/build.gradle.kts")
            .writeText(
                gradleBuildScript(
                    appBuild.relativeTo(projectDir.resolve("app")).invariantSeparatorsPath,
                    "main",
                    dependencies =
                        """
                        api(project(":opted"))
                        api(project(":legacy"))
                        """
                            .trimIndent(),
                    useFakeWorker = true,
                    extraTasks =
                        """
                        tasks.register("printBuildScriptInputs") {
                            val task = tasks.named<com.specificlanguages.mps.MakeBuildSolutions>("generateBuildScripts")
                            val root = rootDir
                            doLast {
                                val t = task.get()
                                println("modulesToLoad=" + t.modulesToLoad.files.map { it.relativeTo(root).invariantSeparatorsPath }.sorted())
                                println("dependencyOutputs=" + t.dependencyOutputs.files.map { it.relativeTo(root).invariantSeparatorsPath }.sorted())
                                println("artifactRoots=" + t.artifactRoots.files.map { it.relativeTo(root).invariantSeparatorsPath }.sorted())
                            }
                        }
                        """,
                )
            )

        val dryRunLines = runner(":app:generateBuildScripts", "--dry-run").build().output.lines()
        assertThat(dryRunLines, hasItem(":opted:make_build-lang SKIPPED"))
        assertThat(dryRunLines, hasItem(":opted:make_build-lang.generator SKIPPED"))
        assertThat(dryRunLines, hasItem(":opted:make_build-rt SKIPPED"))
        assertThat(dryRunLines, hasItem(":legacy:assembleLegacyLibs SKIPPED"))
        assertThat(dryRunLines, not(hasItem(":opted:assembleOptedLibs SKIPPED")))
        assertThat(dryRunLines, not(hasItem(":opted:make_unused SKIPPED")))

        val inputsLines =
            runner(
                    ":app:printBuildScriptInputs",
                    "-x",
                    ":opted:make_build-lang",
                    "-x",
                    ":opted:make_build-lang.generator",
                    "-x",
                    ":opted:make_build-rt",
                    "-x",
                    ":legacy:assembleLegacyLibs",
                )
                .build()
                .output
                .lines()
        assertThat(
            inputsLines,
            hasItem(
                "modulesToLoad=[app/app/app.msd, opted/build-lang/build-lang.mpl, opted/build-rt/build-rt.msd, opted/opted/opted.msd]"
            ),
        )
        assertThat(inputsLines, hasItem(containsString("opted/build-lang/classes_gen")))
        assertThat(inputsLines, hasItem(containsString("opted/build-lang/generator/classes_gen")))
        assertThat(inputsLines, hasItem("artifactRoots=[app/build/dependencies, legacy/build/artifacts/legacyLibs]"))

        runner(":app:generateBuildScripts").build()
        assertThat(projectDir.resolve("app/app/classes_gen/Generated.class").isFile, `is`(true))
    }

    @Test
    fun `opted-in generateBuildScripts fails when a non-opted-in Gradle project dependency omits its build solution from artifacts`() {
        projectDir.resolve("settings.gradle.kts").writeText("""include("legacy", "app")""")
        projectDir.resolve("legacy").mkdirs()
        projectDir.resolve("legacy/legacy.msd").writeText("""<solution name="legacy" uuid="legacy-0000" />""")
        projectDir.resolve("legacy/legacyLibs.xml").writeText("<project/>")
        projectDir
            .resolve("legacy/build.gradle.kts")
            .writeText(
                nonOptedInGradleBuildScript(
                    buildName = "legacyLibs",
                    buildSolutionFile = "legacy.msd",
                    artifactFiles = emptyMap(),
                )
            )

        val appModules = TestModules(projectDir.resolve("app"))
        val app = appModules.solution("app")
        val appBuild =
            appModules.buildSolution(
                "app",
                buildProjects = mapOf("main" to listOf(app)),
                dependencies = listOf("legacy-0000"),
            )
        projectDir
            .resolve("app/build.gradle.kts")
            .writeText(
                gradleBuildScript(
                    appBuild.relativeTo(projectDir.resolve("app")).invariantSeparatorsPath,
                    "main",
                    dependencies = """api(project(":legacy"))""",
                    useFakeWorker = true,
                )
            )

        val result = runner(":app:generateBuildScripts").buildAndFail()
        assertThat(result.output, containsString("Required external module legacy-0000 is not loaded."))
    }

    @Test
    fun `non-opted-in generateBuildScripts loads build-language extensions from opted-in Gradle project dependency`() {
        projectDir.resolve("settings.gradle.kts").writeText("""include("opted", "consumer")""")

        val optedModules = TestModules(projectDir.resolve("opted"))
        val buildLang = optedModules.language("build-lang")
        val optedBuild = optedModules.buildSolution("opted", buildProjects = mapOf("optedLibs" to listOf(buildLang)))
        projectDir
            .resolve("opted/build.gradle.kts")
            .writeText(
                gradleBuildScript(
                    optedBuild.relativeTo(projectDir.resolve("opted")).invariantSeparatorsPath,
                    "optedLibs",
                    useFakeWorker = true,
                )
            )

        val consumerModules = TestModules(projectDir.resolve("consumer"))
        val sol = consumerModules.solution("sol")
        val consumerBuild =
            consumerModules.buildSolution(
                "consumer",
                buildProjects = mapOf("main" to listOf(sol)),
                usedLanguages = listOf("build-lang"),
            )
        projectDir
            .resolve("consumer/build.gradle.kts")
            .writeText(
                gradleBuildScript(
                    consumerBuild.relativeTo(projectDir.resolve("consumer")).invariantSeparatorsPath,
                    "main",
                    dependencies = """api(project(":opted"))""",
                    useFakeWorker = true,
                    optIn = false,
                    extraTasks =
                        """
                        tasks.register("printModulesToLoad") {
                            val task = tasks.named<com.specificlanguages.mps.MakeBuildSolutions>("generateBuildScripts")
                            val root = rootDir
                            doLast {
                                println("modulesToLoad=" + task.get().modulesToLoad.files.map { it.relativeTo(root).invariantSeparatorsPath }.sorted())
                            }
                        }
                        """,
                )
            )

        val dryRunLines = runner(":consumer:generateBuildScripts", "--dry-run").build().output.lines()
        assertThat(dryRunLines, hasItem(":opted:make_build-lang SKIPPED"))
        assertThat(dryRunLines, hasItem(":opted:make_build-lang.generator SKIPPED"))

        val inputsLines =
            runner(
                    ":consumer:printModulesToLoad",
                    "-x",
                    ":opted:make_build-lang",
                    "-x",
                    ":opted:make_build-lang.generator",
                )
                .build()
                .output
                .lines()
        assertThat(
            inputsLines,
            hasItem(
                "modulesToLoad=[consumer/consumer/consumer.msd, opted/build-lang/build-lang.mpl, opted/opted/opted.msd]"
            ),
        )

        runner(":consumer:generateBuildScripts", "--configuration-cache").build()
        assertThat(projectDir.resolve("opted/build-lang/classes_gen/Generated.class").isFile, `is`(true))
        assertThat(projectDir.resolve("consumer/consumer/classes_gen/Generated.class").isFile, `is`(true))
    }

    @Test
    fun `generateBuildScripts fails at execution time when a required external module is not loaded and preserves Ant build script`() {
        val modules = TestModules(projectDir)
        val a = modules.solution("a")
        val buildSol =
            modules.buildSolution(
                buildProjects = mapOf("main" to listOf(a)),
                usedLanguages = listOf("missing-build-lang"),
            )
        val existingScript = projectDir.resolve("main.xml").apply { writeText("<project name=\"tracked\"/>") }
        projectDir
            .resolve("build.gradle.kts")
            .writeText(
                gradleBuildScript(
                    buildSol.relativeTo(projectDir).invariantSeparatorsPath,
                    "main",
                    useFakeWorker = true,
                )
            )

        val result = runner(":generateBuildScripts").buildAndFail()
        assertThat(result.output, containsString("missing-build-lang"))
        assertThat(existingScript.isFile, `is`(true))
        assertThat(existingScript.readText(), `is`("<project name=\"tracked\"/>"))
    }

    private fun runner(vararg arguments: String): GradleRunner =
        GradleRunner.create().withProjectDir(projectDir).withPluginClasspath().withArguments(*arguments)
}
