package com.specificlanguages.mps.scenario

import java.io.File
import java.nio.file.Files
import org.gradle.testkit.runner.BuildResult
import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assertions.fail
import org.junit.jupiter.api.DynamicContainer
import org.junit.jupiter.api.DynamicTest

@DslMarker internal annotation class ScenarioDsl

/**
 * An MPS project with the Gradle build around it, for a scenario to write into a checkout. Paths are relative to the
 * project directory.
 */
internal interface ScenarioMpsProject {
    /** Writes the MPS project and its Gradle build into [projectDir], with a local build cache in [buildCache]. */
    fun writeTo(projectDir: File, buildCache: File)

    /** The directory of module [module]. */
    fun moduleDirectory(module: String): String

    /** A model file of module [module]. */
    fun model(module: String): String
}

/**
 * How a scenario runs, always with the build cache. Each variant runs the whole scenario in fresh directories with a
 * build cache of its own. [STRICT] combines the others; they are there to find out which setting a failure of [STRICT]
 * comes from.
 *
 * A [relocated] variant runs in two checkouts. The first build and the [CacheScenarioBuilder.verify] steps right after
 * it run in one checkout, filling the build cache; the steps after them run in a fresh copy of the MPS project at
 * another path, after the edits before the first build. The first build in the copy, which may be
 * [CacheScenarioBuilder.clean], expects [TaskOutcome.FROM_CACHE] where the scenario expects [TaskOutcome.UP_TO_DATE],
 * because the copy has no outputs yet.
 */
internal enum class Variant(val label: String, val arguments: List<String>, val relocated: Boolean) {
    /** Isolated projects, which turns on the configuration cache, in a relocated checkout. */
    STRICT("relocated checkout with isolated projects", ISOLATED_PROJECTS_ARGUMENTS, relocated = true),
    PLAIN("plain", emptyList(), relocated = false),
    CONFIGURATION_CACHE("configuration cache", listOf("--configuration-cache"), relocated = false),
    ISOLATED_PROJECTS("isolated projects", ISOLATED_PROJECTS_ARGUMENTS, relocated = false),
    RELOCATED_CHECKOUT("relocated checkout", emptyList(), relocated = true),
}

private val ISOLATED_PROJECTS_ARGUMENTS = listOf("-Dorg.gradle.unsafe.isolated-projects=true")

/**
 * A table-driven check of the outcomes of make tasks: an MPS project, then builds, edits and expected outcomes, run in
 * [Variant.STRICT] and each variant that [CacheScenarioBuilder.alsoWith] adds. Returns a container with one test per
 * variant.
 */
internal fun cacheScenario(name: String, block: CacheScenarioBuilder.() -> Unit): DynamicContainer {
    val scenario = CacheScenarioBuilder().apply(block)
    val variants = listOf(Variant.STRICT) + scenario.variants
    return DynamicContainer.dynamicContainer(
        name,
        variants.map { variant ->
            DynamicTest.dynamicTest(variant.label) { scenario.run(variant) }
        },
    )
}

@ScenarioDsl
internal class CacheScenarioBuilder {
    private var mpsProject: ScenarioMpsProject? = null
    private val steps = mutableListOf<Step>()
    internal val variants = mutableListOf<Variant>()

    val plain = Variant.PLAIN
    val configurationCache = Variant.CONFIGURATION_CACHE
    val isolatedProjects = Variant.ISOLATED_PROJECTS
    val relocatedCheckout = Variant.RELOCATED_CHECKOUT

    /** An MPS project built by [block] that [FakeMps] makes. */
    fun mpsProject(block: MpsProjectBuilder.() -> Unit) = mpsProject(MpsProjectBuilder().apply(block))

    fun mpsProject(mpsProject: ScenarioMpsProject) {
        check(this.mpsProject == null) { "The scenario has an MPS project already." }
        this.mpsProject = mpsProject
    }

    /**
     * Runs [tasks], expecting the build to succeed and, if [block] is given, the outcomes it names as [expect] does.
     * Later [expect]s run the same tasks.
     */
    fun build(vararg tasks: String, block: (Expectations.() -> Unit)? = null) {
        steps += Step.Build(tasks.toList(), block?.let { Expectations().apply(it).outcomes }, isClean = false)
    }

    fun edit(block: Edits.() -> Unit) {
        steps += Step.Edit(block)
    }

    /** Deletes the generated directories of the MPS project, as `cleanMpsGenerated` does. */
    fun clean() {
        steps += Step.Build(listOf("cleanMpsGenerated"), expected = null, isClean = true)
    }

    /**
     * Runs the tasks of the last [build] again and checks the outcomes of the make tasks: each make task in the build
     * must be one that [block] names, with the outcome it names.
     */
    fun expect(block: Expectations.() -> Unit) {
        val tasks =
            steps.filterIsInstance<Step.Build>().lastOrNull { !it.isClean }?.tasks
                ?: error("expect needs a build before it.")
        steps += Step.Build(tasks, Expectations().apply(block).outcomes, isClean = false)
    }

    /** Runs [block] on the project directory of the checkout, for checks of the files that the builds wrote. */
    fun verify(block: (projectDir: File) -> Unit) {
        steps += Step.Verify(block)
    }

    /** Runs the scenario also in [variants], besides [Variant.STRICT]: for finding out why that fails. */
    fun alsoWith(vararg variants: Variant) {
        this.variants += variants
    }

    private sealed interface Step {
        class Build(val tasks: List<String>, val expected: Map<String, TaskOutcome>?, val isClean: Boolean) : Step

        class Edit(val block: Edits.() -> Unit) : Step

        class Verify(val block: (File) -> Unit) : Step
    }

    internal fun run(variant: Variant) {
        val project = checkNotNull(mpsProject) { "The scenario has no MPS project." }
        val firstBuild = steps.indexOfFirst { it is Step.Build }
        check(firstBuild >= 0) { "The scenario has no build." }
        val relocation = (firstBuild + 1 until steps.size).firstOrNull { steps[it] !is Step.Verify }
        check(!variant.relocated || relocation != null) {
            "The scenario has no step after its first build to run in the relocated checkout."
        }
        val tempDir = Files.createTempDirectory("cache-scenario").toFile()
        try {
            val buildCache = tempDir.resolve("build-cache")
            var checkout = Checkout(tempDir.resolve("first/project"), project, buildCache, variant, relocated = false)
            for ((index, step) in steps.withIndex()) {
                if (variant.relocated && index == relocation) {
                    val directory = tempDir.resolve("second/nested/project")
                    checkout = Checkout(directory, project, buildCache, variant, relocated = true)
                    steps.take(firstBuild).filterIsInstance<Step.Edit>().forEach { checkout.edit(it.block) }
                }
                when (step) {
                    is Step.Edit -> checkout.edit(step.block)
                    is Step.Build -> checkout.build(step.tasks, step.expected)
                    is Step.Verify -> step.block(checkout.projectDir)
                }
            }
        } finally {
            tempDir.deleteRecursively()
        }
    }

    private class Checkout(
        val projectDir: File,
        val project: ScenarioMpsProject,
        buildCache: File,
        val variant: Variant,
        val relocated: Boolean,
    ) {
        private var built = false
        private val originals = mutableMapOf<File, String?>()

        init {
            project.writeTo(projectDir, buildCache)
        }

        fun edit(block: Edits.() -> Unit) = Edits(projectDir, project, originals).block()

        fun build(tasks: List<String>, expected: Map<String, TaskOutcome>?) {
            // A failed check shows the build output, where caching debug lists the fingerprint of each task input.
            val arguments = tasks + "--build-cache" + "--stacktrace" + "-Dorg.gradle.caching.debug=true"
            val result =
                GradleRunner.create()
                    .withProjectDir(projectDir)
                    .withPluginClasspath()
                    .withArguments(arguments + variant.arguments)
                    .build()
            val firstInRelocatedCheckout = relocated && !built
            built = true
            if (expected != null) check(result, expected, firstInRelocatedCheckout)
        }

        private fun check(result: BuildResult, expected: Map<String, TaskOutcome>, firstInRelocatedCheckout: Boolean) {
            val adjusted = expected.mapValues { (_, outcome) ->
                if (firstInRelocatedCheckout && outcome == TaskOutcome.UP_TO_DATE) TaskOutcome.FROM_CACHE else outcome
            }
            val actual = result.tasks.filter { isMakeTask(it.path) }.associate { it.path to it.outcome }
            if (actual != adjusted) {
                val paths = (actual.keys + adjusted.keys).sorted()
                val table =
                    paths.joinToString("\n") { path ->
                        val marker = if (actual[path] == adjusted[path]) " " else "✗"
                        "$marker $path: expected ${adjusted[path] ?: "not to run"}, was ${actual[path] ?: "not run"}"
                    }
                fail<Unit>("Make task outcomes in variant '${variant.label}' differ:\n$table\n\n${result.output}")
            }
        }

        private fun isMakeTask(path: String): Boolean {
            val name = path.substringAfterLast(':')
            return name.startsWith("make_") || name == "generateBuildScripts"
        }
    }
}

/** Expected outcomes of make tasks, by task name with or without the leading `:`. */
@ScenarioDsl
internal class Expectations {
    internal val outcomes = mutableMapOf<String, TaskOutcome>()

    fun rerun(vararg tasks: String) = expect(tasks, TaskOutcome.SUCCESS)

    fun upToDate(vararg tasks: String) = expect(tasks, TaskOutcome.UP_TO_DATE)

    fun fromCache(vararg tasks: String) = expect(tasks, TaskOutcome.FROM_CACHE)

    fun skipped(vararg tasks: String) = expect(tasks, TaskOutcome.SKIPPED)

    private fun expect(tasks: Array<out String>, outcome: TaskOutcome) {
        for (task in tasks) {
            val path = if (task.startsWith(":")) task else ":$task"
            check(outcomes.put(path, outcome) == null) { "$path is expected twice." }
        }
    }
}

/**
 * Changes to the files of a checkout. [originals] holds the content of each file before its first change, `null` for a
 * file that didn't exist, for [restore].
 */
@ScenarioDsl
internal class Edits(
    private val projectDir: File,
    private val project: ScenarioMpsProject,
    private val originals: MutableMap<File, String?>,
) {
    /** A model of module [module]. */
    fun model(module: String): File = projectDir.resolve(project.model(module))

    /** A file at [path] relative to the project directory. */
    fun projectFile(path: String): File = projectDir.resolve(path)

    /** A file of module [module] at [path] relative to the module directory. */
    fun moduleFile(module: String, path: String): File = projectDir.resolve("${project.moduleDirectory(module)}/$path")

    /** Appends a line break, a change that MPS ignores but a content hash doesn't. */
    fun File.touch() {
        remember()
        appendText("\n")
    }

    fun File.write(text: String) {
        remember()
        parentFile.mkdirs()
        writeText(text)
    }

    fun File.remove() {
        remember()
        delete()
    }

    /** Restores the content that the file had before the scenario changed it, or deletes a file that it created. */
    fun File.restore() {
        check(this in originals) { "$this was not changed." }
        val original = originals.remove(this)
        if (original == null) delete() else writeText(original)
    }

    private fun File.remember() {
        if (this !in originals) originals[this] = if (isFile) readText() else null
    }
}

internal fun assertEmptyDirectory(directory: File) {
    assertTrue(directory.isDirectory, "Expected $directory to be a directory")
    assertTrue(directory.listFiles().isNullOrEmpty(), "Expected $directory to be empty")
}
