package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.ExtraOutputRules
import com.specificlanguages.mps.modelparser.ModuleId
import java.io.File
import org.gradle.api.GradleException
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.hasItem
import org.hamcrest.Matchers.hasItems
import org.hamcrest.Matchers.not
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir

class ExtraOutputsPlanTest {
    @TempDir lateinit var dir: File

    private val modules by lazy { TestModules(dir) }

    private fun plan(vararg listed: File, extraOutputs: ExtraOutputRules): MakeTaskPlan {
        val buildSolution = modules.buildSolution(buildProjects = mapOf("main" to listed.toList()))
        return planMakeTasks(modules.builds(buildSolution, "main"), emptyMap(), extraOutputs = extraOutputs)
    }

    private fun MakeTaskPlan.task(name: String) = moduleCyclePlans.single { it.gradleTaskName == name }

    private fun assertPlanningFails(plan: MakeTaskPlan): GradleException =
        assertThrows<GradleException> { plan.moduleCyclePlans }

    @Test
    fun `matches direct, devkit-exported, and engaged languages and module rules`() {
        val docLang = modules.language("doc", generatorUsedLanguages = listOf("doc"))
        val extKit = modules.devkit("extKit", exportedLanguages = listOf("doc", "ext-doc"))
        val ownKit = modules.devkit("ownKit", extended = listOf("extKit"))
        val directUser = modules.solution("directUser", usedLanguages = listOf("doc"))
        val externalUser = modules.solution("externalUser", usedLanguages = listOf("ext-doc"))
        val devkitUser = modules.solution("devkitUser")
        modules.model(devkitUser, "m1", devKits = listOf("ownKit"))
        val engagedUser = modules.solution("engagedUser")
        modules.model(engagedUser, "m1", engaged = listOf("ext-doc"))
        val extendedLang = modules.language("extendedLang", extended = listOf("doc"))
        val extCompiled = modules.solution("extCompiled", compile = "ext", usedLanguages = listOf("doc"))
        val plain = modules.solution("plain")

        val rules =
            ExtraOutputRules(
                byLanguage =
                    mapOf(
                        ModuleId("doc") to listOf("doc_gen"),
                        ModuleId("ext-doc") to listOf("ext_doc_gen"),
                        ModuleId("unmatched-lang") to listOf("ignored"),
                    ),
                byModule =
                    mapOf(
                        ModuleId("plain") to listOf("custom_out"),
                        ModuleId("build") to listOf("build_extra"),
                        ModuleId("unmatched-module") to listOf("ignored"),
                    ),
            )

        val plan =
            plan(
                docLang,
                extKit,
                ownKit,
                directUser,
                externalUser,
                devkitUser,
                engagedUser,
                extendedLang,
                extCompiled,
                plain,
                extraOutputs = rules,
            )

        // Direct use matches language rule
        assertThat(
            plan.task("make_directUser").files.outputDirectories.map { it.relativeTo(dir).invariantSeparatorsPath },
            hasItem("directUser/doc_gen"),
        )
        assertEquals(
            mapOf(ModuleId("directUser") to listOf("doc_gen")),
            plan.task("make_directUser").extraOutputPathsByModule,
        )

        // Generator of docLang uses doc -> generator gets generator/doc_gen; docLang itself does not
        assertThat(
            plan.task("make_doc.generator").files.outputDirectories.map { it.relativeTo(dir).invariantSeparatorsPath },
            hasItem("doc/generator/doc_gen"),
        )
        assertEquals(
            mapOf(ModuleId("doc-generator") to listOf("doc_gen")),
            plan.task("make_doc.generator").extraOutputPathsByModule,
        )
        assertEquals(emptyMap<ModuleId, List<String>>(), plan.task("make_doc").extraOutputPathsByModule)

        // External language use matches by ID
        assertEquals(
            mapOf(ModuleId("externalUser") to listOf("ext_doc_gen")),
            plan.task("make_externalUser").extraOutputPathsByModule,
        )

        // Own extended devkit exports both doc and ext-doc
        assertEquals(
            mapOf(ModuleId("devkitUser") to listOf("doc_gen", "ext_doc_gen")),
            plan.task("make_devkitUser").extraOutputPathsByModule,
        )

        // Engaged language matches
        assertEquals(
            mapOf(ModuleId("engagedUser") to listOf("ext_doc_gen")),
            plan.task("make_engagedUser").extraOutputPathsByModule,
        )

        // Extending a language does NOT count as using it
        assertEquals(emptyMap<ModuleId, List<String>>(), plan.task("make_extendedLang").extraOutputPathsByModule)

        // compile="ext" modules have no make task, so language rules do not produce extra outputs for them
        assertThat(
            plan.extraOutputDirectories.map { it.relativeTo(dir).invariantSeparatorsPath },
            not(hasItem("extCompiled/doc_gen")),
        )

        // Per-module rule matches solution and build solution
        assertEquals(mapOf(ModuleId("plain") to listOf("custom_out")), plan.task("make_plain").extraOutputPathsByModule)
        assertThat(
            plan.buildSolutionPlan.files.outputDirectories.map { it.relativeTo(dir).invariantSeparatorsPath },
            hasItem("build/build_extra"),
        )
        assertEquals(mapOf(ModuleId("build") to listOf("build_extra")), plan.buildSolutionPlan.extraOutputPathsByModule)

        // Planned extra output directories are exposed on MakeTaskPlan for cleanMpsGenerated
        assertEquals(
            listOf(
                "build/build_extra",
                "devkitUser/doc_gen",
                "devkitUser/ext_doc_gen",
                "directUser/doc_gen",
                "doc/generator/doc_gen",
                "engagedUser/ext_doc_gen",
                "externalUser/ext_doc_gen",
                "plain/custom_out",
            ),
            plan.extraOutputDirectories.map { it.relativeTo(dir).invariantSeparatorsPath }.sorted(),
        )
        // Matched rules on same module deduplicate cleanly across language + module rules
        val dedupRules =
            ExtraOutputRules(
                byLanguage = mapOf(ModuleId("doc") to listOf("doc_gen")),
                byModule = mapOf(ModuleId("directUser") to listOf("doc_gen")),
            )
        val dedupPlan = plan(docLang, directUser, extraOutputs = dedupRules)
        assertEquals(
            mapOf(ModuleId("directUser") to listOf("doc_gen")),
            dedupPlan.task("make_directUser").extraOutputPathsByModule,
        )
        assertEquals(
            1,
            dedupPlan.task("make_directUser").files.outputDirectories.count {
                it.relativeTo(dir).invariantSeparatorsPath == "directUser/doc_gen"
            },
        )
    }

    @Test
    fun `matches build solutions via language rules, skips external devkits, and combines module cycles`() {
        val docLang = modules.language("doc")
        val ownKit = modules.devkit("ownKit", exportedLanguages = listOf("doc"))
        val cycleA = modules.solution("cycleA", dependencies = listOf("cycleB"), usedLanguages = listOf("doc"))
        val cycleB = modules.solution("cycleB", dependencies = listOf("cycleA"))
        val externalKitUser = modules.solution("externalKitUser")
        modules.model(externalKitUser, "m1", devKits = listOf("unlisted-kit"))

        val rules =
            ExtraOutputRules(
                byLanguage = mapOf(ModuleId("doc") to listOf("doc_gen")),
                byModule = mapOf(ModuleId("cycleB") to listOf("b_out")),
            )

        // Case 1: build solution uses doc directly
        val directBuild = modules.buildSolution("directBuild", buildProjects = mapOf("main" to listOf(docLang)))
        modules.model(directBuild, "usesDoc", languages = listOf("doc"))
        val directBuildPlan = planMakeTasks(modules.builds(directBuild, "main"), emptyMap(), extraOutputs = rules)
        assertEquals(
            mapOf(ModuleId("directBuild") to listOf("doc_gen")),
            directBuildPlan.buildSolutionPlan.extraOutputPathsByModule,
        )

        // Case 2: build solution imports own devkit exporting doc + listed cycle + external devkit
        val kitBuild =
            modules.buildSolution(
                "kitBuild",
                buildProjects = mapOf("main" to listOf(docLang, ownKit, cycleA, cycleB, externalKitUser)),
            )
        modules.model(kitBuild, "usesKit", devKits = listOf("ownKit"))
        val kitPlan = planMakeTasks(modules.builds(kitBuild, "main"), emptyMap(), extraOutputs = rules)
        assertEquals(
            mapOf(ModuleId("kitBuild") to listOf("doc_gen")),
            kitPlan.buildSolutionPlan.extraOutputPathsByModule,
        )
        assertEquals(
            emptyMap<ModuleId, List<String>>(),
            kitPlan.task("make_externalKitUser").extraOutputPathsByModule,
        )
        val cycleTask = kitPlan.task("make_cycleA_cycle")
        assertEquals(
            mapOf(ModuleId("cycleA") to listOf("doc_gen"), ModuleId("cycleB") to listOf("b_out")),
            cycleTask.extraOutputPathsByModule,
        )
        assertThat(
            cycleTask.files.outputDirectories.map { it.relativeTo(dir).invariantSeparatorsPath },
            hasItems("cycleA/doc_gen", "cycleB/b_out"),
        )
    }

    @Test
    fun `matches devkit rules directly, through extended own devkits, and for external devkits`() {
        val baseKit = modules.devkit("baseKit", extended = listOf("ext-base-kit"))
        val ownKit = modules.devkit("ownKit", extended = listOf("baseKit"))
        val ownKitUser = modules.solution("ownKitUser")
        modules.model(ownKitUser, "m1", devKits = listOf("ownKit"))
        val directExternalUser = modules.solution("directExternalUser")
        modules.model(directExternalUser, "m1", devKits = listOf("direct-ext-kit"))
        val extCompiled = modules.solution("extCompiled", compile = "ext")
        modules.model(extCompiled, "m1", devKits = listOf("direct-ext-kit"))
        val dedupUser = modules.solution("dedupUser")
        modules.model(dedupUser, "m1", languages = listOf("doc"), devKits = listOf("direct-ext-kit"))

        val rules =
            ExtraOutputRules(
                byLanguage = mapOf(ModuleId("doc") to listOf("doc_gen")),
                byDevKit =
                    mapOf(
                        ModuleId("ownKit") to listOf("own_kit_gen"),
                        ModuleId("baseKit") to listOf("base_kit_gen"),
                        ModuleId("ext-base-kit") to listOf("ext_base_kit_gen"),
                        ModuleId("direct-ext-kit") to listOf("doc_gen", "xml_gen"),
                        ModuleId("unmatched-kit") to listOf("ignored"),
                    ),
                byModule = mapOf(ModuleId("dedupUser") to listOf("doc_gen")),
            )

        val kitPlan =
            plan(baseKit, ownKit, ownKitUser, directExternalUser, extCompiled, dedupUser, extraOutputs = rules)

        // Own devkit matches directly, via extended own devkit, and via external devkit extended by own devkit
        assertEquals(
            mapOf(ModuleId("ownKitUser") to listOf("base_kit_gen", "ext_base_kit_gen", "own_kit_gen")),
            kitPlan.task("make_ownKitUser").extraOutputPathsByModule,
        )
        assertThat(
            kitPlan.task("make_ownKitUser").files.outputDirectories.map { it.relativeTo(dir).invariantSeparatorsPath },
            hasItems("ownKitUser/base_kit_gen", "ownKitUser/ext_base_kit_gen", "ownKitUser/own_kit_gen"),
        )

        // Direct external devkit matches
        assertEquals(
            mapOf(ModuleId("directExternalUser") to listOf("doc_gen", "xml_gen")),
            kitPlan.task("make_directExternalUser").extraOutputPathsByModule,
        )
        assertThat(
            kitPlan.task("make_directExternalUser").files.outputDirectories.map {
                it.relativeTo(dir).invariantSeparatorsPath
            },
            hasItems("directExternalUser/doc_gen", "directExternalUser/xml_gen"),
        )

        // Deduplicates cleanly across language + devkit + module rules
        assertEquals(
            mapOf(ModuleId("dedupUser") to listOf("doc_gen", "xml_gen")),
            kitPlan.task("make_dedupUser").extraOutputPathsByModule,
        )
        assertEquals(
            1,
            kitPlan.task("make_dedupUser").files.outputDirectories.count {
                it.relativeTo(dir).invariantSeparatorsPath == "dedupUser/doc_gen"
            },
        )

        // Non-made modules (compile="ext" and devkits) produce no extra outputs
        val cleaned = kitPlan.extraOutputDirectories.map { it.relativeTo(dir).invariantSeparatorsPath }
        assertThat(cleaned, not(hasItem("extCompiled/doc_gen")))
        assertThat(cleaned, not(hasItem("ownKit/own_kit_gen")))
    }

    @Test
    fun `matches devkit rules on nested generators and build solutions`() {
        val baseKit = modules.devkit("baseKit", extended = listOf("ext-base-kit"))
        val ownKit = modules.devkit("ownKit", extended = listOf("baseKit"))
        val genLang = modules.language("genLang", generatorDevKits = listOf("direct-ext-kit"))
        val buildSolution =
            modules.buildSolution("kitBuild", buildProjects = mapOf("main" to listOf(baseKit, ownKit, genLang)))
        modules.model(buildSolution, "usesKit", devKits = listOf("ownKit"))

        val rules =
            ExtraOutputRules(
                byDevKit =
                    mapOf(
                        ModuleId("ownKit") to listOf("own_kit_gen"),
                        ModuleId("baseKit") to listOf("base_kit_gen"),
                        ModuleId("ext-base-kit") to listOf("ext_base_kit_gen"),
                        ModuleId("direct-ext-kit") to listOf("xml_gen"),
                    )
            )
        val kitPlan = planMakeTasks(modules.builds(buildSolution, "main"), emptyMap(), extraOutputs = rules)

        // Build solution matches devkit rules through own devkit chain
        assertEquals(
            mapOf(ModuleId("kitBuild") to listOf("base_kit_gen", "ext_base_kit_gen", "own_kit_gen")),
            kitPlan.buildSolutionPlan.extraOutputPathsByModule,
        )

        // Nested generator whose templates import a devkit gets generator/<dir>; its language does not
        assertEquals(
            mapOf(ModuleId("genLang-generator") to listOf("xml_gen")),
            kitPlan.task("make_genLang.generator").extraOutputPathsByModule,
        )
        assertThat(
            kitPlan.task("make_genLang.generator").files.outputDirectories.map {
                it.relativeTo(dir).invariantSeparatorsPath
            },
            hasItem("genLang/generator/xml_gen"),
        )
        assertEquals(emptyMap<ModuleId, List<String>>(), kitPlan.task("make_genLang").extraOutputPathsByModule)
    }

    @Test
    fun `explicit caches sibling extra output directory coexists without overlap`() {
        val solution = modules.solution("xmlUser", usedLanguages = listOf("xml"))
        val rules = ExtraOutputRules(byLanguage = mapOf(ModuleId("xml") to listOf("xml_gen", "xml_gen.caches")))

        val plan = plan(solution, extraOutputs = rules)

        assertEquals(
            mapOf(ModuleId("xmlUser") to listOf("xml_gen", "xml_gen.caches")),
            plan.task("make_xmlUser").extraOutputPathsByModule,
        )
        assertThat(
            plan.task("make_xmlUser").files.outputDirectories.map { it.relativeTo(dir).invariantSeparatorsPath },
            hasItems("xmlUser/xml_gen", "xmlUser/xml_gen.caches"),
        )
    }

    @Test
    fun `extra outputs flow to downstream dependencyOutputs and published per-module variants`() {
        val dep = modules.solution("dep")
        val consumer = modules.solution("consumer", dependencies = listOf("dep"))
        val rules = ExtraOutputRules(byModule = mapOf(ModuleId("dep") to listOf("doc_gen")))

        val plan = plan(dep, consumer, extraOutputs = rules)

        assertThat(
            plan.task("make_consumer").files.dependencyOutputs.map { it.relativeTo(dir).invariantSeparatorsPath },
            hasItem("dep/doc_gen"),
        )
        val depVariant = plan.moduleVariantPlans.single { it.moduleId == ModuleId("dep") }
        assertThat(depVariant.files.map { it.relativeTo(dir).invariantSeparatorsPath }, hasItem("dep/doc_gen"))
    }

    @Test
    fun `fails when extra outputs overlap sources or other output directories`() {
        val a = modules.solution("a", modelRoot = "doc_gen")
        val sourceOverlap =
            assertPlanningFails(
                plan(a, extraOutputs = ExtraOutputRules(byModule = mapOf(ModuleId("a") to listOf("doc_gen"))))
            )
        assertThat(sourceOverlap.message, containsString("which MPS writes for module a"))

        val nestedSameModule =
            assertPlanningFails(
                plan(
                    modules.solution("b"),
                    extraOutputs =
                        ExtraOutputRules(byModule = mapOf(ModuleId("b") to listOf("doc_gen", "doc_gen/html"))),
                )
            )
        assertThat(nestedSameModule.message, containsString("overlapping output directories"))
        assertThat(nestedSameModule.message, containsString("for b"))

        val insideSourceGen =
            assertPlanningFails(
                plan(
                    modules.solution("c"),
                    extraOutputs = ExtraOutputRules(byModule = mapOf(ModuleId("c") to listOf("source_gen/docs"))),
                )
            )
        assertThat(insideSourceGen.message, containsString("overlapping output directories"))

        val nestedLang = modules.language("nestedLang")
        val crossSub = modules.solution("nestedLang/sub", id = "sub")
        val crossModule =
            assertPlanningFails(
                plan(
                    nestedLang,
                    crossSub,
                    extraOutputs =
                        ExtraOutputRules(
                            byModule =
                                mapOf(
                                    ModuleId("nestedLang") to listOf("sub/nestedLang/doc_gen"),
                                    ModuleId("sub") to listOf("doc_gen"),
                                )
                        ),
                )
            )
        assertThat(crossModule.message, containsString("for nestedLang and"))
        assertThat(crossModule.message, containsString("for nestedLang/sub"))

        val sourceInsideExtraOutput =
            assertPlanningFails(
                plan(
                    modules.solution("d", modelRoot = "sub/models"),
                    extraOutputs = ExtraOutputRules(byModule = mapOf(ModuleId("d") to listOf("sub"))),
                )
            )
        assertThat(sourceInsideExtraOutput.message, containsString("contains"))
        assertThat(sourceInsideExtraOutput.message, containsString("for module d"))
    }
}
