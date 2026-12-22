package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.deps.DevKitDeps
import com.specificlanguages.mps.deps.GenerationPlanDeps
import com.specificlanguages.mps.deps.GeneratorDeps
import com.specificlanguages.mps.deps.LanguageDeps
import com.specificlanguages.mps.deps.ModuleDeps
import com.specificlanguages.mps.deps.ModuleId
import com.specificlanguages.mps.deps.SolutionDeps
import io.kotest.property.Arb
import io.kotest.property.arbitrary.long
import io.kotest.property.checkAll
import kotlin.random.Random
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

private const val EXPORT_CLOSURE_ITERATIONS = 200

/**
 * Property-based tests for [ModuleGraph.exportClosure], centered on the split-graph equivalence invariants that govern
 * per-module variants across **Gradle project** boundaries (including 3-Gradle-project transitive chains).
 *
 * Properties run over randomly generated combined and partitioned graphs with an invariant-preserving shrinker. On
 * failure, Kotest prints a seed that can be replayed via `-Dkotest.proptest.default.seed=<seed>`.
 */
class ModuleGraphExportClosurePropertyTest {
    @Test
    fun `two-project split with exportClosure covers combined generationClosure and runtimeClosure`() =
        runBlocking<Unit> {
            checkAll(EXPORT_CLOSURE_ITERATIONS, arbTwoProjectSplit()) { partition ->
                val aIds = partition.tierIds(0)
                val bIds = partition.tierIds(1)
                val upstream = partition.tierGraph(0)
                val downstream = partition.tierGraph(1)
                val combined = partition.combinedGraph()
                val roots = partition.roots
                val rootSet = roots.toSet()

                for ((name, closureOf) in CLOSURE_QUERIES) {
                    val combinedClosure = closureOf(combined, roots)
                    val localClosure = closureOf(downstream, roots)
                    assertEquals(
                        combinedClosure.modules.filter { it.id in bIds }.toSet(),
                        localClosure.modules.toSet(),
                        "$name: local closure in B must match combined projection onto B",
                    )

                    val (splitModules, splitExternal) =
                        resolveAgainstUpstream(localClosure.modules, localClosure.external, upstream)
                    assertTrue(
                        combinedClosure.modules.toSet().all { it in splitModules },
                        "$name: split resolution must cover all combined closure modules",
                    )
                    assertTrue(
                        combinedClosure.external.all { it in splitExternal },
                        "$name: split resolution must cover all combined external IDs",
                    )
                    assertTrue(splitModules.none { it in rootSet }, "$name: split closure must not include roots")
                    assertTrue(
                        splitExternal.none { it in aIds || it in bIds },
                        "$name: split external IDs must not contain own modules of A or B",
                    )
                    assertTrue(
                        (splitModules - combinedClosure.modules.toSet()).all { it.id in aIds },
                        "$name: any conservative extra modules must come strictly from upstream A",
                    )

                    val solutionOnlyBoundary =
                        (localClosure.external intersect aIds).all { upstream.module(it)?.deps is SolutionDeps }
                    if (solutionOnlyBoundary) {
                        assertEquals(combinedClosure.modules.toSet(), splitModules, "$name: exact on solution boundary")
                        assertEquals(
                            combinedClosure.external,
                            splitExternal,
                            "$name: exact external on solution boundary",
                        )
                    }
                }
            }
        }

    @Test
    fun `three-project chain split with transitive exportClosure forwarding covers combined closures`() =
        runBlocking<Unit> {
            checkAll(EXPORT_CLOSURE_ITERATIONS, arbThreeProjectChain()) { partition ->
                val aIds = partition.tierIds(0)
                val bIds = partition.tierIds(1)
                val cIds = partition.tierIds(2)
                val projectA = partition.tierGraph(0)
                val projectB = partition.tierGraph(1)
                val projectC = partition.tierGraph(2)
                val combinedAB = partition.subGraphUpTo(1)
                val combined = partition.combinedGraph()
                val roots = partition.roots
                val rootSet = roots.toSet()

                for ((name, closureOf) in CLOSURE_QUERIES) {
                    val combinedClosure = closureOf(combined, roots)
                    val localClosure = closureOf(projectC, roots)
                    assertEquals(
                        combinedClosure.modules.filter { it.id in cIds }.toSet(),
                        localClosure.modules.toSet(),
                        "$name: local closure in C must match combined projection onto C",
                    )

                    val (withB, afterB) = resolveAgainstUpstream(localClosure.modules, localClosure.external, projectB)
                    val (splitModules, splitExternal) = resolveAgainstUpstream(withB, afterB, projectA)
                    assertTrue(
                        combinedClosure.modules.toSet().all { it in splitModules },
                        "$name: 3-project split must cover all combined closure modules",
                    )
                    assertTrue(
                        combinedClosure.external.all { it in splitExternal },
                        "$name: 3-project split must cover all combined external IDs",
                    )
                    assertTrue(splitModules.none { it in rootSet }, "$name: 3-project split must exclude roots")
                    assertTrue(
                        splitExternal.none { it in aIds || it in bIds || it in cIds },
                        "$name: 3-project split external IDs must not contain own modules",
                    )
                    assertTrue(
                        (splitModules - combinedClosure.modules.toSet()).all { it.id in aIds || it.id in bIds },
                        "$name: extra modules in 3-project split must come only from A or B",
                    )
                }

                for (module in partition.tierModules(1)) {
                    val combinedABExport = combinedAB.exportClosure(module)
                    val bExport = projectB.exportClosure(module)
                    val (forwardedModules, forwardedExternal) =
                        resolveAgainstUpstream(bExport.modules, bExport.external, projectA)

                    assertEquals(
                        combinedABExport.modules.filter { it.id in bIds }.toSet(),
                        bExport.modules.toSet(),
                        "B.exportClosure(${module.id}) must match B-projection of (A ∪ B).exportClosure",
                    )
                    assertTrue(
                        combinedABExport.modules.toSet().all { it in forwardedModules },
                        "Forwarded B->A exportClosure(${module.id}) must cover (A ∪ B).exportClosure",
                    )
                    assertTrue(
                        combinedABExport.external.all { it in forwardedExternal },
                        "Forwarded external IDs for ${module.id} must cover (A ∪ B) external IDs",
                    )
                    assertTrue(
                        forwardedExternal.none { it in aIds || it in bIds },
                        "Forwarded external IDs for ${module.id} must not include A or B modules",
                    )
                }
            }
        }

    @Test
    fun `split-graph resolution is exact when cross-project references target only solutions`() =
        runBlocking<Unit> {
            checkAll(EXPORT_CLOSURE_ITERATIONS, arbTwoProjectSplit(solutionBoundaryOnly = true)) { partition ->
                val upstream = partition.tierGraph(0)
                val downstream = partition.tierGraph(1)
                val combined = partition.combinedGraph()
                val roots = partition.roots

                for ((name, closureOf) in CLOSURE_QUERIES) {
                    val combinedClosure = closureOf(combined, roots)
                    val localClosure = closureOf(downstream, roots)
                    val (splitModules, splitExternal) =
                        resolveAgainstUpstream(localClosure.modules, localClosure.external, upstream)

                    assertEquals(
                        combinedClosure.modules.toSet(),
                        splitModules,
                        "$name: split modules must equal combined modules on solution boundary",
                    )
                    assertEquals(
                        combinedClosure.external,
                        splitExternal,
                        "$name: split external IDs must equal combined external IDs on solution boundary",
                    )
                }
            }
        }

    @Test
    fun `exportClosure of a language or devkit matches a consumer generationClosure up to generator-source runtimes`() =
        runBlocking<Unit> {
            checkAll(EXPORT_CLOSURE_ITERATIONS, arbModuleGraph()) { data ->
                val graph = data.toGraph()
                val strippedData =
                    data.copy(
                        modules =
                            data.modules.map { module ->
                                when (val deps = module.deps) {
                                    is GeneratorDeps ->
                                        module.withGeneratorEdges(externalTemplateGenerators = emptyList())
                                    is DevKitDeps -> {
                                        val plan = deps.generationPlan()
                                        if (plan != null) {
                                            module.withDevKitEdges(
                                                generationPlan =
                                                    GenerationPlanDeps(
                                                        plan.planModules(),
                                                        plan.requiredLanguages(),
                                                        emptyList(),
                                                    )
                                            )
                                        } else {
                                            module
                                        }
                                    }
                                    is LanguageDeps,
                                    is SolutionDeps -> module
                                }
                            }
                    )
                val strippedGraph = strippedData.toGraph()

                for (module in data.modules) {
                    val consumer =
                        when (module.deps) {
                            is LanguageDeps ->
                                syntheticSolution(
                                    ModuleId("consumer-of-${module.id.value()}"),
                                    usedLanguages = listOf(module.id),
                                )
                            is DevKitDeps ->
                                syntheticSolution(
                                    ModuleId("consumer-of-${module.id.value()}"),
                                    importedDevKits = listOf(module.id),
                                )
                            is SolutionDeps,
                            is GeneratorDeps -> continue
                        }
                    val fullExport = graph.exportClosure(module)
                    val fullConsumer = ModuleGraph(data.modules + consumer).generationClosure(listOf(consumer))
                    assertTrue(
                        fullConsumer.modules.all { it in fullExport.modules },
                        "exportClosure(${module.id}) must contain consumer generationClosure modules",
                    )
                    assertTrue(
                        fullConsumer.external.all { it in fullExport.external },
                        "exportClosure(${module.id}) must contain consumer generationClosure external IDs",
                    )

                    val strippedModule = strippedData.moduleById(module.id)
                    val strippedExport = strippedGraph.exportClosure(strippedModule)
                    val strippedConsumer =
                        ModuleGraph(strippedData.modules + consumer).generationClosure(listOf(consumer))
                    assertEquals(
                        strippedConsumer.modules,
                        strippedExport.modules,
                        "Without external-templates/plan-generators, exportClosure(${module.id}) must equal consumer generationClosure",
                    )
                    assertEquals(
                        strippedConsumer.external,
                        strippedExport.external,
                        "Without external-templates/plan-generators, exportClosure(${module.id}).external must equal consumer external",
                    )
                }
            }
        }

    @Test
    fun `exportClosure satisfies self-inclusion, runtime-closedness, sorting, deduplication, purity, and order-invariance`() =
        runBlocking<Unit> {
            checkAll(EXPORT_CLOSURE_ITERATIONS, arbModuleGraph(), Arb.long()) { data, seed ->
                val graph = data.toGraph()
                val shuffled = data.toGraph(data.modules.shuffled(Random(seed)))

                for (module in data.modules) {
                    val exported = graph.exportClosure(module)
                    assertTrue(module in exported.modules, "exportClosure(${module.id}) must include itself")
                    assertClosureSortedAndUnique(exported, "exportClosure(${module.id})")
                    assertExternalIdsPure(graph, exported, "exportClosure(${module.id})")

                    val reClosed = graph.runtimeClosure(exported.modules)
                    assertEquals(
                        emptyList<LoadedModule>(),
                        reClosed.modules,
                        "exportClosure(${module.id}) must be runtime-closed",
                    )
                    assertTrue(
                        reClosed.external.all { it in exported.external },
                        "runtimeClosure of exportClosure(${module.id}) must not discover new external IDs",
                    )

                    val fromShuffled = shuffled.exportClosure(module)
                    assertEquals(exported.modules, fromShuffled.modules)
                    assertEquals(exported.external, fromShuffled.external)
                    assertEquals(exported.files, fromShuffled.files)
                }
            }
        }

    @Test
    fun `exportClosure enforces subtype behavior for Solution, Language, Generator, and DevKit`() =
        runBlocking<Unit> {
            checkAll(EXPORT_CLOSURE_ITERATIONS, arbModuleGraph()) { data ->
                val graph = data.toGraph()
                for (module in data.modules) {
                    val exported = graph.exportClosure(module)
                    val exportedIds = exported.modules.map { it.id }.toSet()

                    fun assertCovered(id: ModuleId, reason: String) {
                        val present = if (graph.module(id) != null) id in exportedIds else id in exported.external
                        assertTrue(present, "Expected $id ($reason) in exportClosure(${module.id})")
                    }

                    when (val deps = module.deps) {
                        is SolutionDeps -> {
                            val rt = graph.runtimeClosure(listOf(module))
                            val expectedModules =
                                (listOf(module) + rt.modules).sortedWith(compareBy({ it.file }, { it.id }))
                            assertEquals(expectedModules, exported.modules)
                            assertEquals(rt.external, exported.external)
                        }
                        is LanguageDeps ->
                            assertLanguageOrGeneratorExported(
                                listOf(module.id),
                                data,
                                graph,
                                exported.external,
                                ::assertCovered,
                            )
                        is GeneratorDeps -> {
                            assertCovered(deps.sourceLanguage(), "sourceLanguage of generator ${module.id}")
                            assertLanguageRuntimesCovered(
                                deps.sourceLanguage(),
                                graph,
                                exported.external,
                                ::assertCovered,
                                "for exportClosure(${module.id})",
                            )
                            assertLanguageOrGeneratorExported(
                                listOf(module.id),
                                data,
                                graph,
                                exported.external,
                                ::assertCovered,
                            )
                        }
                        is DevKitDeps -> {
                            val devKits = collectExtendedDevKits(listOf(module.id), graph, ::assertCovered)
                            for (kit in devKits) {
                                for (solId in kit.exportedSolutions()) {
                                    assertCovered(solId, "solution exported by devkit ${kit.id()}")
                                }
                            }
                            val plan = deps.generationPlan()
                            if (plan != null) {
                                for (planMod in plan.planModules()) {
                                    assertCovered(planMod, "plan module of devkit ${module.id}")
                                }
                            }
                            val startIds =
                                devKits.flatMap { it.exportedLanguages() } +
                                    plan?.requiredLanguages().orEmpty() +
                                    plan?.requiredGenerators().orEmpty()
                            assertLanguageOrGeneratorExported(
                                startIds,
                                data,
                                graph,
                                exported.external,
                                ::assertCovered,
                            )
                        }
                    }
                }
            }
        }

    @Test
    fun `exportClosure does not leak design deps, generate-into languages, own language imports, or sibling generators`() =
        runBlocking<Unit> {
            checkAll(EXPORT_CLOSURE_ITERATIONS, arbModuleGraph()) { data ->
                assertDesignDependenciesDoNotLeakIntoExportClosure(data)
                assertGenerateIntoTargetLanguageDoesNotLeak(data)
                assertFreshFixtureNonLeakage(data)
            }
        }

    private fun resolveAgainstUpstream(
        initialModules: Collection<LoadedModule>,
        initialExternal: Collection<ModuleId>,
        upstream: ModuleGraph,
    ): Pair<Set<LoadedModule>, Set<ModuleId>> {
        val modules = initialModules.toMutableSet()
        val external = mutableSetOf<ModuleId>()
        for (extId in initialExternal) {
            val upstreamModule = upstream.module(extId)
            if (upstreamModule == null) {
                external.add(extId)
            } else {
                val exported = upstream.exportClosure(upstreamModule)
                modules.addAll(exported.modules)
                external.addAll(exported.external)
            }
        }
        return modules to external
    }

    private fun assertLanguageOrGeneratorExported(
        startIds: Collection<ModuleId>,
        data: GeneratedModuleGraph,
        graph: ModuleGraph,
        externalIds: Set<ModuleId>,
        assertCovered: (ModuleId, String) -> Unit,
    ) {
        val visited = linkedSetOf<ModuleId>()
        val pending = ArrayDeque(startIds)
        while (pending.isNotEmpty()) {
            val id = pending.removeFirst()
            if (!visited.add(id)) continue
            assertCovered(id, "reachable in language/generator expansion")
            val module = graph.module(id)
            when (val deps = module?.deps) {
                is LanguageDeps -> {
                    assertLanguageRuntimesCovered(
                        id,
                        graph,
                        externalIds,
                        assertCovered,
                        "in language expansion",
                    )
                    pending.addAll(deps.extendedLanguages() + deps.generators())
                }
                is GeneratorDeps -> {
                    assertLanguageRuntimesCovered(
                        deps.sourceLanguage(),
                        graph,
                        externalIds,
                        assertCovered,
                        "in generator expansion",
                    )
                    pending.addAll(
                        usedAndEngagedLanguagesOf(module, data) +
                            generationPlanGeneratorsOf(module, data) +
                            deps.externalTemplateGenerators()
                    )
                }
                is SolutionDeps,
                is DevKitDeps,
                null -> {}
            }
        }
    }

    private fun collectExtendedDevKits(
        startIds: Collection<ModuleId>,
        graph: ModuleGraph,
        assertCovered: (ModuleId, String) -> Unit,
    ): List<DevKitDeps> {
        val kits = mutableListOf<DevKitDeps>()
        val seen = mutableSetOf<ModuleId>()
        val pending = ArrayDeque(startIds)
        while (pending.isNotEmpty()) {
            val id = pending.removeFirst()
            if (!seen.add(id)) continue
            assertCovered(id, "extended devkit chain")
            (graph.module(id)?.deps as? DevKitDeps)?.let { kit ->
                kits.add(kit)
                pending.addAll(kit.extendedDevKits())
            }
        }
        return kits
    }

    private fun assertDesignDependenciesDoNotLeakIntoExportClosure(data: GeneratedModuleGraph) {
        val originalGraph = data.toGraph()
        val (perturbed, _) = withAddedDesignDependencies(data)
        val perturbedGraph = perturbed.toGraph()
        for (module in data.modules) {
            val expected = originalGraph.exportClosure(module)
            val actual = perturbedGraph.exportClosure(perturbed.moduleById(module.id))
            assertEquals(expected.modules.map { it.id }, actual.modules.map { it.id })
            assertEquals(expected.external, actual.external)
        }
    }

    private fun assertGenerateIntoTargetLanguageDoesNotLeak(data: GeneratedModuleGraph) {
        val targetLang = data.modules.firstOrNull { it.deps is LanguageDeps } ?: return
        val baseExport = data.toGraph().exportClosure(targetLang)

        val genIntoRtId = ModuleId("fresh-export-geninto-rt")
        val genIntoGenId = ModuleId("fresh-export-geninto-gen")
        val genIntoTargetId = ModuleId("fresh-export-geninto-target")
        val updatedLang = targetLang.withAddedDependencies(ModuleDeps.SCOPE_GENERATE_INTO, listOf(genIntoTargetId))
        val perturbedData =
            data.copy(
                modules =
                    data.modules.map { if (it.id == targetLang.id) updatedLang else it } +
                        listOf(
                            syntheticLanguage(
                                genIntoTargetId,
                                runtimes = listOf(genIntoRtId),
                                generators = listOf(genIntoGenId),
                            ),
                            syntheticGenerator(genIntoGenId, sourceLanguage = genIntoTargetId),
                            syntheticSolution(genIntoRtId),
                        )
            )
        val actual = perturbedData.toGraph().exportClosure(updatedLang)
        val actualIds = actual.modules.map { it.id }.toSet()

        assertTrue(genIntoRtId in actualIds, "generate-into target runtime must enter exportClosure(L)")
        assertFalse(genIntoTargetId in actualIds, "generate-into target language must not enter exportClosure(L)")
        assertFalse(genIntoGenId in actualIds, "generate-into target generator must not enter exportClosure(L)")
        assertEquals(baseExport.external, actual.external)
    }

    private fun assertFreshFixtureNonLeakage(data: GeneratedModuleGraph) {
        val originalGraph = data.toGraph()
        val fixture = withFreshLanguageFixture(data)
        val metaRt = syntheticSolution(ModuleId("fresh-meta-rt"))
        val metaGen = syntheticGenerator(ModuleId("fresh-meta-gen"), sourceLanguage = ModuleId("fresh-meta-lang"))
        val metaLang =
            syntheticLanguage(
                ModuleId("fresh-meta-lang"),
                runtimes = listOf(metaRt.id),
                generators = listOf(metaGen.id),
            )
        val siblingGen =
            syntheticGenerator(ModuleId("fresh-top-lang-sibling-gen"), sourceLanguage = fixture.language.id)
        val langDeps = fixture.language.deps as LanguageDeps
        val baseLangImports = data.modules.filter { it.deps is LanguageDeps }.take(2).map { it.id }
        val updatedLang =
            fixture.language
                .withLanguageEdges(generators = langDeps.generators() + siblingGen.id)
                .withImports(usedLanguages = baseLangImports + metaLang.id)
        val extendedGraph =
            ModuleGraph(
                data.modules +
                    listOf(
                        updatedLang,
                        fixture.runtime,
                        fixture.generator,
                        siblingGen,
                        fixture.dependentSolution,
                        metaLang,
                        metaGen,
                        metaRt,
                    )
            )

        for (module in data.modules) {
            val expected = originalGraph.exportClosure(module)
            val actual = extendedGraph.exportClosure(module)
            assertEquals(expected.modules, actual.modules)
            assertEquals(expected.external, actual.external)
        }

        val depExportIds = extendedGraph.exportClosure(fixture.dependentSolution).modules.map { it.id }.toSet()
        assertTrue(updatedLang.id in depExportIds)
        assertFalse(fixture.runtime.id in depExportIds)
        assertFalse(fixture.generator.id in depExportIds)
        assertFalse(siblingGen.id in depExportIds)

        val langExportIds = extendedGraph.exportClosure(updatedLang).modules.map { it.id }.toSet()
        assertTrue(metaRt.id in langExportIds)
        assertFalse(metaLang.id in langExportIds)
        assertFalse(metaGen.id in langExportIds)

        val genExportIds = extendedGraph.exportClosure(fixture.generator).modules.map { it.id }.toSet()
        assertTrue(updatedLang.id in genExportIds)
        assertTrue(fixture.runtime.id in genExportIds)
        assertFalse(siblingGen.id in genExportIds)
    }

    companion object {
        private val CLOSURE_QUERIES: List<Pair<String, (ModuleGraph, Collection<LoadedModule>) -> ModuleClosure>> =
            listOf(
                "generationClosure" to { graph, roots -> graph.generationClosure(roots) },
                "runtimeClosure" to { graph, roots -> graph.runtimeClosure(roots) },
            )
    }
}
