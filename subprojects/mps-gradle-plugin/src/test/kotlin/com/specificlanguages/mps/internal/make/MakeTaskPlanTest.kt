package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.deps.ModuleDepsFile
import com.specificlanguages.mps.deps.ModuleId
import com.specificlanguages.mps.internal.worker.protocol.GeneratorOptions
import com.specificlanguages.mps.scenario.MpsProjectBuilder
import com.specificlanguages.mps.scenario.MpsProjectBuilder.MpsBuildProject
import java.io.File
import org.gradle.api.GradleException
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.containsString
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir

class MakeTaskPlanTest {
    @TempDir lateinit var dir: File

    private val modules by lazy { TestModules(dir) }

    /** Plans the make tasks of the MPS build `main`, whose MPS build project lists [listed]. */
    private fun plan(vararg listed: File, buildSolutionDependencies: List<String> = emptyList()): MakeTaskPlan {
        val buildSolution =
            modules.buildSolution(
                buildProjects = mapOf("main" to listed.toList()),
                dependencies = buildSolutionDependencies,
            )
        return planMakeTasks(modules.builds(buildSolution, "main"), emptyMap())
    }

    private fun MakeTaskPlan.task(name: String) = moduleCyclePlans.single { it.gradleTaskName == name }

    private fun MakeTaskPlan.taskNames() = moduleCyclePlans.map { it.gradleTaskName }

    private fun List<File>.names() = map { it.nameWithoutExtension }

    @Test
    fun `reading the module graph and planning the make tasks read each file once`(@TempDir projectDir: File) {
        MpsProjectBuilder()
            .apply {
                language("l")
                solution("a", dependsOn = "l")
                testSolution("t", dependsOn = "a")
            }
            .writeTo(projectDir, projectDir.resolve("build-cache"))
        val reads = mutableMapOf<File, Int>()
        val read: FileReader = { file ->
            reads.merge(file.canonicalFile, 1, Int::plus)
            readFromDisk(file)
        }
        // The main and tests builds share the build solution.
        val buildSolution = projectDir.resolve(MpsProjectBuilder.BUILD_SOLUTION_DESCRIPTOR)
        val builds =
            MpsBuildProject.entries.map {
                ResolvedMpsBuild(it.buildName, buildSolution, projectDir.resolve(it.antBuildScript))
            }

        val plan = planMakeTasks(builds, emptyMap(), read)

        assertEquals(listOf("make_l", "make_a", "make_t"), plan.taskNames())
        assertEquals(
            listOf("build.xml", "tests.xml"),
            plan.buildSolutionPlan.files.antBuildScripts.map { it.relativeTo(projectDir).path }.sorted(),
        )
        assertEquals(emptyMap<File, Int>(), reads.filterValues { it > 1 })
    }

    @Test
    fun `the build solution make task reads only the listed modules that the build solutions reach`() {
        val a = modules.solution("a", usedLanguages = listOf("lang"))
        modules.model(a, "kit", devKits = listOf("kit"), engaged = listOf("engaged"))
        val lang = modules.language("lang", generatorExternalTemplates = listOf("templates-generator"))
        val engaged = modules.language("engaged")
        val templates = modules.language("templates")
        val kit = modules.devkit("kit", exportedSolutions = listOf("exported"))
        val exported = modules.solution("exported")
        val unreached = modules.solution("unreached")
        val buildSolution =
            modules.buildSolution(
                buildProjects = mapOf("main" to listOf(a, lang, engaged, templates, kit, exported, unreached)),
                dependencies = listOf("a"),
            )
        val read = mutableSetOf<File>()
        val reader: FileReader = { file -> readFromDisk(file).also { read.add(file.canonicalFile) } }

        val plan = planMakeTasks(modules.builds(buildSolution, "main"), emptyMap(), reader)

        assertEquals(
            listOf("a", "build", "exported", "kit"),
            plan.buildSolutionPlan.files.modulesToLoad.names().sorted(),
        )
        assertEquals(
            listOf(buildSolution, a, lang, engaged, templates, kit, exported)
                .map { ModuleDepsFile.depsFileFor(it.toPath()).toFile().canonicalFile }
                .sorted(),
            read.sorted(),
        )
        plan.moduleCyclePlans
        assertTrue(ModuleDepsFile.depsFileFor(unreached.toPath()).toFile().canonicalFile in read)
    }

    @Test
    fun `module cycles become one make task named after the first module, made after the tasks they need`() {
        val plan =
            plan(
                modules.solution("c", dependencies = listOf("b")),
                modules.solution("b", dependencies = listOf("a")),
                modules.solution("a", dependencies = listOf("b", "x")),
                modules.solution("x"),
            )

        assertEquals(listOf("make_x", "make_a_cycle", "make_c"), plan.taskNames())
        assertEquals(listOf("a", "b"), plan.task("make_a_cycle").moduleNames)
        assertEquals(setOf("a", "b", "x"), plan.task("make_a_cycle").files.modulesToLoad.names().toSet())
        assertEquals(listOf("make_x"), plan.task("make_a_cycle").predecessors)
        assertEquals(setOf("make_a_cycle", "make_x"), plan.task("make_c").predecessors.toSet())
        assertEquals(setOf("a", "b", "c", "x"), plan.task("make_c").files.modulesToLoad.names().toSet())
        assertEquals("main", plan.task("make_c").mpsBuildName)
    }

    @Test
    fun `devkits and ext modules get no make task but are loaded`() {
        val plan =
            plan(
                modules.solution("lib", compile = "ext"),
                modules.language("lang"),
                modules.devkit("kit", exportedLanguages = listOf("lang")),
                // The devkit is loaded because the descriptor of user refers to it.
                modules.solution("user", dependencies = listOf("lib", "kit"), usedLanguages = listOf("lang")),
            )

        assertEquals(listOf("make_lang", "make_lang.generator", "make_user"), plan.taskNames().sorted())
        assertEquals(setOf("user", "lib", "lang", "kit"), plan.task("make_user").files.modulesToLoad.names().toSet())
        assertEquals(setOf("make_lang", "make_lang.generator"), plan.task("make_user").predecessors.toSet())
    }

    @Test
    fun `a module whose models use a devkit loads it and is made after the solutions it exports`() {
        val user = modules.solution("user")
        modules.model(user, "user.main", devKits = listOf("kit"))
        val plan = plan(user, modules.devkit("kit", exportedSolutions = listOf("plan")), modules.solution("plan"))

        assertEquals(setOf("user", "kit", "plan"), plan.task("make_user").files.modulesToLoad.names().toSet())
        assertEquals(listOf("make_plan"), plan.task("make_user").predecessors)
    }

    @Test
    fun `modules without a facet that MPS generates into get no make task`() {
        val plan =
            plan(
                modules.solution("plain", compile = null),
                modules.language("lang", compile = null),
                modules.solution("user", dependencies = listOf("plain"), usedLanguages = listOf("lang")),
            )

        assertEquals(listOf("make_lang.generator", "make_user"), plan.taskNames().sorted())
        assertEquals(setOf("user", "plain", "lang"), plan.task("make_user").files.modulesToLoad.names().toSet())
    }

    @Test
    fun `a generator is made by a make task of its own, after its language and the modules it needs`() {
        val lang = modules.language("lang", generatorDependencies = listOf("runtime"))
        val plan = plan(modules.solution("runtime"), lang, modules.solution("user", usedLanguages = listOf("lang")))

        assertEquals(emptyList<String>(), plan.task("make_lang").predecessors)
        assertEquals(listOf(ModuleId("lang")), plan.task("make_lang").moduleIds)
        val generator = plan.task("make_lang.generator")
        assertEquals(listOf(ModuleId("lang-generator")), generator.moduleIds)
        assertEquals(setOf("make_lang", "make_runtime"), generator.predecessors.toSet())
        assertEquals(listOf("lang", "runtime"), generator.files.modulesToLoad.names())
        assertEquals(listOf(ModuleId("lang-generator")), generator.files.moduleSources.map { it.moduleId })
        assertEquals(
            setOf(ModuleId("lang"), ModuleId("runtime")),
            generator.files.dependencySources.map { it.moduleId }.toSet(),
        )
        assertEquals(
            setOf("make_lang", "make_lang.generator", "make_runtime"),
            plan.task("make_user").predecessors.toSet(),
        )
    }

    @Test
    fun `fails when the directories that MPS writes for two modules overlap`() {
        val lang = modules.language("lang")
        val langDeps = ModuleDepsFile.depsFileFor(lang.toPath()).toFile()
        val original = langDeps.readText()
        langDeps.writeText(original.replace("generator/classes_gen", "classes_gen"))

        val same = assertPlanningFails(plan(lang))
        assertThat(same.message, containsString("${dir.resolve("lang/classes_gen").canonicalFile} for lang and "))
        assertThat(same.message, containsString("for lang.generator"))

        langDeps.writeText(original.replace("generator/classes_gen", "classes_gen/nested"))
        val nested = assertPlanningFails(plan(lang))
        assertThat(
            nested.message,
            containsString(
                "${dir.resolve("lang/classes_gen").canonicalFile} for lang and " +
                    "${dir.resolve("lang/classes_gen/nested").canonicalFile} for lang.generator"
            ),
        )
    }

    @Test
    fun `a generator is made after its language's runtimes, the language itself is not`() {
        // Runtimes written in their own languages.
        val plan =
            plan(
                modules.language("lang", runtimes = listOf("rt")),
                modules.solution("rt", usedLanguages = listOf("lang")),
                modules.language("plain", generator = false, runtimes = listOf("plain-rt")),
                modules.solution("plain-rt", usedLanguages = listOf("plain")),
            )

        assertEquals(
            listOf("make_lang", "make_lang.generator_cycle", "make_plain", "make_plain-rt"),
            plan.taskNames().sorted(),
        )
        assertEquals(listOf("lang.generator", "rt"), plan.task("make_lang.generator_cycle").moduleNames)
        assertEquals(listOf("make_plain"), plan.task("make_plain-rt").predecessors)
        assertEquals(listOf("plain"), plan.task("make_plain").files.modulesToLoad.names())
    }

    @Test
    fun `build solutions are made by the build solution make task, which tasks that load them run after`() {
        val lang = modules.language("lang")
        val user = modules.solution("user", dependencies = listOf("build"))
        val plan = plan(lang, user, buildSolutionDependencies = listOf("lang"))

        assertEquals(listOf("make_lang", "make_lang.generator", "make_user"), plan.taskNames().sorted())
        assertFalse(plan.task("make_lang").runsAfterBuildSolutionMakeTask)
        assertTrue(plan.task("make_user").runsAfterBuildSolutionMakeTask)

        val files = plan.buildSolutionPlan.files
        assertEquals(listOf("build", "lang"), files.modulesToLoad.names())
        assertEquals(listOf(ModuleId("lang")), files.dependencySources.map { it.moduleId })
        assertEquals(emptyList<File>(), files.dependencyOutputs)
        assertEquals(listOf(dir.resolve("main.xml")), files.antBuildScripts)
        assertEquals(listOf(lang, user), files.listedModuleDescriptors)
    }

    @Test
    fun `the build solutions of published main builds are exported with their runtime closure and sources`() {
        val a = modules.solution("a", usedLanguages = listOf("lang"))
        val lang = modules.language("lang")
        val buildSolution =
            modules.buildSolution(
                buildProjects = mapOf("main" to listOf(a, lang), "tests" to emptyList()),
                dependencies = listOf("a"),
            )
        val builds = modules.builds(buildSolution, "main", "tests")

        val exports = planMakeTasks(builds, emptyMap()).buildSolutionPlan.exports(listOf(buildSolution))

        assertEquals(
            listOf("build/build.msd", "a/a.msd", "build/models", "a/models"),
            exports.map { it.relativeTo(dir).invariantSeparatorsPath },
        )
    }

    @Test
    fun `nothing is exported without published main builds`() {
        val buildSolution = modules.buildSolution(buildProjects = mapOf("main" to emptyList()))

        assertEquals(
            emptyList<File>(),
            planMakeTasks(modules.builds(buildSolution, "main"), emptyMap()).buildSolutionPlan.exports(emptyList()),
        )
    }

    @Test
    fun `make tasks take the generator options and Java level of their MPS build project`() {
        val buildSolution =
            modules.buildSolution(
                buildProjects =
                    mapOf("main" to listOf(modules.solution("a")), "tests" to listOf(modules.solution("t"))),
                settings = mapOf("tests" to TestModules.BuildSettings(parallelThreads = 3, javaLevel = "17")),
            )

        val plan = planMakeTasks(modules.builds(buildSolution, "main", "tests"), emptyMap())

        assertEquals(GeneratorOptions.DEFAULTS, plan.task("make_a").generatorOptions)
        assertEquals(null, plan.task("make_a").javaLevel)
        assertEquals(3, plan.task("make_t").generatorOptions.parallelThreads())
        assertEquals("17", plan.task("make_t").javaLevel)
    }

    @Test
    fun `a make task uses the files in the directories of the modules it makes and loads`() {
        val plan = plan(modules.solution("a", dependencies = listOf("b")), modules.solution("b"))

        assertTrue(plan.task("make_a").hasModuleDirectoryContaining(dir.resolve("a/lib")))
        assertTrue(plan.task("make_a").hasModuleDirectoryContaining(dir.resolve("sub/../a/lib")))
        assertTrue(plan.task("make_a").hasModuleDirectoryContaining(dir.canonicalFile.resolve("a/lib")))
        assertTrue(plan.task("make_a").hasModuleDirectoryContaining(dir.resolve("b/lib")))
        assertFalse(plan.task("make_b").hasModuleDirectoryContaining(dir.resolve("a/lib")))
        assertFalse(plan.task("make_b").hasModuleDirectoryContaining(dir))
    }

    @Test
    fun `fails on a module in two MPS builds`() {
        val a = modules.solution("a")
        val buildSolution = modules.buildSolution(buildProjects = mapOf("one" to listOf(a), "two" to listOf(a)))

        val e = assertPlanningFails(modules.builds(buildSolution, "one", "two"))

        assertThat(e.message, containsString("Module a is part of MPS builds one and two"))
    }

    @Test
    fun `fails on a cycle across MPS builds`() {
        val a = modules.solution("a", dependencies = listOf("b"))
        val b = modules.solution("b", dependencies = listOf("a"))
        val buildSolution = modules.buildSolution(buildProjects = mapOf("one" to listOf(a), "two" to listOf(b)))

        val e = assertPlanningFails(modules.builds(buildSolution, "one", "two"))

        assertThat(e.message, containsString("Modules a, b depend on each other cyclically but belong to different"))
    }

    @Test
    fun `fails when the descriptor of a listed module doesn't exist`() {
        val e = assertPlanningFails(plan(dir.resolve("missing/missing.msd")))

        assertThat(e.message, containsString("Module missing of MPS build main not found"))
    }

    @Test
    fun `fails when the build solution doesn't exist, but not for the build solution make task`() {
        val builds = listOf(ResolvedMpsBuild("main", dir.resolve("build/build.msd"), dir.resolve("main.xml")))

        val plan = planMakeTasks(builds, emptyMap())

        assertEquals(listOf(dir.resolve("build/build.msd")), plan.buildSolutionPlan.files.modulesToLoad)
        val e = assertThrows<GradleException> { plan.moduleCyclePlans }
        assertThat(e.message, containsString("Module deps file for build solution of MPS build main not found"))
    }

    @Test
    fun `fails when no MPS build project has the antBuildScript as its Ant build script`() {
        val buildSolution = modules.buildSolution(buildProjects = mapOf("main" to emptyList()))
        val builds = listOf(ResolvedMpsBuild("other", buildSolution, dir.resolve("other.xml")))

        val e = assertPlanningFails(builds)

        assertThat(
            e.message,
            containsString(
                "the antBuildScript of MPS build other, as its Ant build script. MPS build projects found: main"
            ),
        )
    }

    @Test
    fun `fails without an antBuildScript, but neither reads build models nor fails for the build solution make task`() {
        val buildSolution = modules.buildSolution(buildProjects = mapOf("main" to listOf(modules.solution("a"))))
        // Its header can be read, but it isn't well-formed XML after the header.
        dir.resolve("build/models/broken.mps")
            .writeText("""<model ref="r:broken(broken)"><persistence version="9" /><languages /><broken></model>""")

        val plan = planMakeTasks(listOf(ResolvedMpsBuild("main", buildSolution, null)), emptyMap())

        assertEquals(listOf(buildSolution), plan.buildSolutionPlan.files.modulesToLoad)
        val e = assertThrows<GradleException> { plan.moduleCyclePlans }
        assertThat(e.message, containsString("MPS build main has no antBuildScript"))
    }

    @Test
    fun `records missing deps files without failing planning when descriptors exist on disk`() {
        val a = modules.solution("a")
        val buildSolution = modules.buildSolution(buildProjects = mapOf("main" to listOf(a)))
        val missingDeps = ModuleDepsFile.depsFileFor(a.toPath()).toFile()
        assertTrue(missingDeps.delete())

        val plan = planMakeTasks(modules.builds(buildSolution, "main"), emptyMap())

        assertEquals(emptyList<ModuleCycleMakeTaskPlan>(), plan.moduleCyclePlans)
        assertEquals(listOf(missingDeps.absoluteFile.normalize()), plan.missingDepsFiles)
    }

    @Test
    fun `reads MPS build projects from build models in file-per-root persistence`() {
        val a = modules.solution("a")
        val t = modules.solution("t", dependencies = listOf("a"))
        val buildSolution =
            modules.buildSolution(buildProjects = mapOf("main" to listOf(a), "tests" to listOf(t)), filePerRoot = true)
        val modelDir = dir.resolve("build/models/build")
        modelDir.resolve("notes.txt").writeText("ignored")
        modelDir.resolve("nested").apply { mkdirs() }.resolve("ignored.mpsr").writeText("<broken")

        val reads = mutableMapOf<File, Int>()
        val read: FileReader = { file ->
            reads.merge(file.canonicalFile, 1, Int::plus)
            readFromDisk(file)
        }

        val plan = planMakeTasks(modules.builds(buildSolution, "main", "tests"), emptyMap(), read)

        assertEquals(listOf("make_a", "make_t"), plan.taskNames())
        assertEquals(
            listOf("main.xml", "tests.xml"),
            plan.buildSolutionPlan.files.antBuildScripts.map { it.relativeTo(dir).invariantSeparatorsPath }.sorted(),
        )
        assertEquals(emptyMap<File, Int>(), reads.filterValues { it > 1 })
    }

    @Test
    fun `fails when a model root contains a directory that MPS writes`() {
        val plan = plan(modules.solution("a", modelRoot = "."))

        val e = assertThrows<GradleException> { plan.moduleCyclePlans }

        assertThat(e.message, containsString("a model root or Java library of module a, contains"))
        assertThat(e.message, containsString("which MPS writes for module a"))
    }

    @Test
    fun `make tasks don't load devkits that export a language that their modules use`() {
        val plan =
            plan(
                modules.language("lang"),
                modules.solution("user", usedLanguages = listOf("lang")),
                modules.devkit("kit", exportedLanguages = listOf("lang"), exportedSolutions = listOf("plan")),
                modules.solution("plan"),
            )

        assertEquals(listOf("make_lang", "make_lang.generator", "make_plan", "make_user"), plan.taskNames().sorted())
        assertEquals(setOf("make_lang", "make_lang.generator"), plan.task("make_user").predecessors.toSet())
        assertEquals(
            listOf("user/user.msd", "lang/lang.mpl"),
            plan.task("make_user").files.modulesToLoad.map { it.relativeTo(dir).invariantSeparatorsPath },
        )
    }

    @Test
    fun `a make task loads and reads the outputs of the modules made before its own outside their generation closure`() {
        // Generating a needs no design dependency, but MPS makes the dependency first.
        val plan = plan(modules.solution("a", design = listOf("b")), modules.solution("b"))

        val makeA = plan.task("make_a")
        assertEquals(listOf("make_b"), makeA.predecessors)
        assertEquals(
            listOf("a/a.msd", "b/b.msd"),
            makeA.files.modulesToLoad.map { it.relativeTo(dir).invariantSeparatorsPath },
        )
        assertEquals(
            listOf("b/classes_gen", "b/source_gen", "b/source_gen.caches"),
            makeA.files.dependencyOutputs.map { it.relativeTo(dir).invariantSeparatorsPath },
        )
    }

    @Test
    fun `fails when a Java library or model root contains a directory that MPS writes for another module`() {
        val a = modules.solution("a")
        val library =
            assertThrows<GradleException> {
                plan(a, modules.solution("b", javaLibraries = listOf("../a"))).moduleCyclePlans
            }
        assertThat(library.message, containsString("a model root or Java library of module b, contains"))
        assertThat(library.message, containsString("which MPS writes for module a"))

        val modelRoot =
            assertThrows<GradleException> {
                plan(a, modules.solution("c", modelRoot = "../a")).moduleCyclePlans
            }
        assertThat(modelRoot.message, containsString("of module c, contains"))
    }

    @Test
    fun `modules that make tasks don't make may have the directories that MPS would write in their sources`() {
        val plan = plan(modules.solution("e", compile = "ext", modelRoot = "."))

        assertEquals(emptyList<String>(), plan.taskNames())
    }

    @Test
    fun `fails when a model root is a directory that MPS writes`() {
        val plan = plan(modules.solution("a", modelRoot = "source_gen"))

        val e = assertThrows<GradleException> { plan.moduleCyclePlans }

        assertThat(e.message, containsString("which MPS writes for module a"))
    }

    @Test
    fun `make tasks list sorted external module IDs from generation closure`() {
        val user = modules.solution("user", dependencies = listOf("ext-b", "ext-a"), usedLanguages = listOf("ext-lang"))
        val plan = plan(user)

        assertEquals(
            listOf(ModuleId("ext-a"), ModuleId("ext-b"), ModuleId("ext-lang")),
            plan.task("make_user").externalModuleIds,
        )
    }

    @Test
    fun `build solution plan lists sorted external module IDs from generation closure`() {
        val a = modules.solution("a")
        val buildSolution =
            modules.buildSolution(
                buildProjects = mapOf("main" to listOf(a)),
                dependencies = listOf("ext-b", "ext-a"),
                usedLanguages = listOf("ext-build-lang"),
            )
        val plan = planMakeTasks(modules.builds(buildSolution, "main"), emptyMap())

        assertEquals(
            listOf(ModuleId("ext-a"), ModuleId("ext-b"), ModuleId("ext-build-lang")),
            plan.buildSolutionPlan.externalModuleIds,
        )
    }

    @Test
    fun `module variant plans cover only published main builds, with export closures and helper builds`() {
        val helper = modules.solution("helper", dependencies = listOf("ext-helper"))
        val lib = modules.solution("lib", dependencies = listOf("helper", "ext-lib"))
        val extOnly = modules.solution("ext-only", compile = "ext")
        val lang = modules.language("lang", generatorDependencies = listOf("helper"))
        val kit = modules.devkit("kit", exportedLanguages = listOf("lang"), exportedSolutions = listOf("lib"))
        val testOnly = modules.solution("test-only", dependencies = listOf("lib"))
        val buildSolution =
            modules.buildSolution(
                buildProjects =
                    mapOf(
                        "main" to listOf(lib, extOnly, lang, kit),
                        "internal" to listOf(helper),
                        "tests" to listOf(testOnly),
                    )
            )
        val builds =
            listOf(
                ResolvedMpsBuild("main", buildSolution, dir.resolve("main.xml"), published = true),
                ResolvedMpsBuild("internal", buildSolution, dir.resolve("internal.xml"), published = false),
                ResolvedMpsBuild("tests", buildSolution, dir.resolve("tests.xml"), published = false),
            )

        val plan = planMakeTasks(builds, emptyMap())
        val variantsById = plan.moduleVariantPlans.associateBy { it.moduleId }

        assertEquals(
            setOf(
                ModuleId("lib"),
                ModuleId("ext-only"),
                ModuleId("lang"),
                ModuleId("lang-generator"),
                ModuleId("kit"),
            ),
            variantsById.keys,
        )

        val libVariant = variantsById.getValue(ModuleId("lib"))
        assertEquals(listOf("make_helper", "make_lib"), libVariant.makeTaskNames.sorted())
        assertEquals(listOf(ModuleId("ext-helper"), ModuleId("ext-lib")), libVariant.externalModuleIds)
        assertThat(
            libVariant.files.map { it.relativeTo(dir).invariantSeparatorsPath },
            org.hamcrest.Matchers.hasItems(
                "lib/lib.msd",
                "lib/models",
                "lib/classes_gen",
                "helper/helper.msd",
                "helper/classes_gen",
            ),
        )

        val extOnlyVariant = variantsById.getValue(ModuleId("ext-only"))
        assertEquals(emptyList<String>(), extOnlyVariant.makeTaskNames)
        assertEquals(
            listOf("ext-only/ext-only.msd", "ext-only/models"),
            extOnlyVariant.files.map { it.relativeTo(dir).invariantSeparatorsPath },
        )

        val langVariant = variantsById.getValue(ModuleId("lang"))
        assertEquals(listOf("make_helper", "make_lang", "make_lang.generator"), langVariant.makeTaskNames.sorted())
    }

    @Test
    fun `a published build solution listed in a main build gets a variant that marks includesBuildSolutions`() {
        val helper = modules.solution("helper")
        val buildSolution =
            modules.buildSolution(buildProjects = mapOf("main" to listOf(helper)), dependencies = listOf("helper"))
        // Rebuild the build solution so it lists itself in main as well.
        val selfListingBuild =
            modules.buildSolution(
                buildProjects = mapOf("main" to listOf(helper, buildSolution)),
                dependencies = listOf("helper"),
            )
        val plan = planMakeTasks(modules.builds(selfListingBuild, "main"), emptyMap())
        val variant = plan.moduleVariantPlans.single { it.moduleId == ModuleId("build") }

        assertTrue(variant.includesBuildSolutions)
        assertEquals(listOf("make_helper"), variant.makeTaskNames)
        assertThat(
            variant.files.map { it.relativeTo(dir).invariantSeparatorsPath },
            org.hamcrest.Matchers.hasItems("build/build.msd", "build/classes_gen", "helper/classes_gen"),
        )
    }

    private fun assertPlanningFails(builds: List<ResolvedMpsBuild>): GradleException =
        assertThrows<GradleException> { planMakeTasks(builds, emptyMap()).moduleCyclePlans }

    private fun assertPlanningFails(plan: MakeTaskPlan): GradleException =
        assertThrows<GradleException> { plan.moduleCyclePlans }
}
