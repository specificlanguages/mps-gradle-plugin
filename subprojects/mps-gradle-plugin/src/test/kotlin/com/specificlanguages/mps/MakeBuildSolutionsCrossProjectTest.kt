package com.specificlanguages.mps

import com.specificlanguages.mps.internal.make.TestModules
import java.io.File
import org.gradle.testkit.runner.GradleRunner
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.endsWith
import org.hamcrest.Matchers.hasItem
import org.hamcrest.Matchers.hasItems
import org.hamcrest.Matchers.`is`
import org.hamcrest.Matchers.not
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class MakeBuildSolutionsCrossProjectTest {
    @TempDir lateinit var projectDir: File

    @Test
    fun `generateAntBuildScripts loads upstream build-language extensions from opted-in and non-opted-in Gradle projects`() {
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
                        printTaskInputsTask(
                            "printBuildScriptInputs",
                            "makeBuildSolutionsUsingWorker",
                            "com.specificlanguages.mps.MakeBuildSolutions",
                        ),
                )
            )

        val dryRunLines = runner(":app:generateAntBuildScripts", "--dry-run").build().output.lines()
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
            hasItems(
                "input=app/app/app.msd",
                "input=opted/build-lang/build-lang.mpl",
                "input=opted/build-rt/build-rt.msd",
                "input=opted/opted/opted.msd",
                "input=opted/build-lang/classes_gen",
                "input=opted/build-lang/generator/classes_gen",
                "input=app/build/dependencies",
                "input=legacy/build/artifacts/legacyLibs",
            ),
        )

        runner(":app:generateAntBuildScripts").build()
        assertThat(projectDir.resolve("app/app/classes_gen/Generated.class").isFile, `is`(true))
    }

    @Test
    fun `opted-in generateAntBuildScripts fails when a non-opted-in Gradle project dependency omits its build solution from artifacts`() {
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

        val result = runner(":app:generateAntBuildScripts").buildAndFail()
        assertThat(result.output, containsString("Required external module legacy-0000 is not loaded."))
    }

    @Test
    fun `non-opted-in generateAntBuildScripts uses execute-generators without reading deps files or upstream make tasks`() {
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

        projectDir.resolve("consumer").mkdirs()
        projectDir.resolve("consumer/consumer.msd").writeText("""<solution name="consumer" uuid="consumer-0000" />""")
        projectDir
            .resolve("consumer/build.gradle.kts")
            .writeText(
                gradleBuildScript(
                    "consumer.msd",
                    "main",
                    dependencies =
                        """
                        api(project(":opted"))
                        executeGenerators(files())
                        """
                            .trimIndent(),
                    useFakeWorker = false,
                    optIn = false,
                    extraTasks =
                        """
                        tasks.register("printMode") {
                            val task = tasks.named("makeBuildSolutionsUsingBackend")
                            val hasMakeBuildSolutions = tasks.names.contains("makeBuildSolutionsUsingWorker")
                            doLast {
                                val t = task.get() as org.gradle.api.internal.TaskInternal
                                println("untracked=" + t.reasonNotToTrackState.isPresent)
                                println("hasMakeBuildSolutions=" + hasMakeBuildSolutions)
                                for (f in t.inputs.files.files) println("input=" + f.name)
                            }
                        }
                        """,
                )
            )

        val dryRunLines = runner(":consumer:generateAntBuildScripts", "--dry-run").build().output.lines()
        assertThat(dryRunLines, hasItem(":opted:setup SKIPPED"))
        assertThat(dryRunLines, not(hasItem(":opted:make_build-lang SKIPPED")))

        val modeLines = runner(":consumer:printMode").build().output.lines()
        assertThat(modeLines, hasItem("untracked=true"))
        assertThat(modeLines, hasItem("hasMakeBuildSolutions=false"))
        assertThat(modeLines, not(hasItem(endsWith(".msd"))))
    }

    @Test
    fun `generateAntBuildScripts fails at execution time when a required external module is not loaded and preserves Ant build script`() {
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

        val result = runner(":generateAntBuildScripts").buildAndFail()
        assertThat(result.output, containsString("missing-build-lang"))
        assertThat(existingScript.isFile, `is`(true))
        assertThat(existingScript.readText(), `is`("<project name=\"tracked\"/>"))
    }

    private fun runner(vararg arguments: String): GradleRunner = runner(projectDir, *arguments)
}
