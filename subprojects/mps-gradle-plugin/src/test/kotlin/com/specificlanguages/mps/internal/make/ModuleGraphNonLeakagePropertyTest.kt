package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.deps.DevKitDeps
import com.specificlanguages.mps.deps.LanguageDeps
import com.specificlanguages.mps.deps.ModelModuleDeps
import com.specificlanguages.mps.deps.ModuleDeps
import com.specificlanguages.mps.deps.ModuleId
import io.kotest.property.checkAll
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

private const val NON_LEAKAGE_ITERATIONS = 200

/**
 * Metamorphic soundness (non-leakage) property tests for [ModuleGraph.runtimeClosure] and
 * [ModuleGraph.generationClosure].
 *
 * Rather than re-implementing closure traversal, each property perturbs a random **own module** graph with fresh
 * unreferenced modules/edges and verifies that MPS exclusion rules prevent over-inclusion. On failure, Kotest prints a
 * seed that can be replayed via `-Dkotest.proptest.default.seed=<seed>`.
 */
class ModuleGraphNonLeakagePropertyTest {
    @Test
    fun `adding design dependencies changes neither runtimeClosure nor generationClosure`() =
        runBlocking<Unit> {
            checkAll(NON_LEAKAGE_ITERATIONS, arbGraphWithRoots()) { (data, roots) ->
                val originalGraph = data.toGraph()
                val originalRuntime = originalGraph.runtimeClosure(roots)
                val originalGeneration = originalGraph.generationClosure(roots)

                val (perturbedData, freshDesignOwnId) = withAddedDesignDependencies(data)
                val perturbedGraph = perturbedData.toGraph()
                val perturbedRoots = roots.map { perturbedData.moduleById(it.id) }

                val perturbedRuntime = perturbedGraph.runtimeClosure(perturbedRoots)
                val perturbedGeneration = perturbedGraph.generationClosure(perturbedRoots)

                assertClosuresUnchangedById(originalRuntime, originalGeneration, perturbedRuntime, perturbedGeneration)

                val nonDevKitRoot = perturbedRoots.firstOrNull { it.deps is ModelModuleDeps }
                if (nonDevKitRoot != null) {
                    assertTrue(
                        freshDesignOwnId in perturbedGraph.makeOrder().reachableFrom(listOf(nonDevKitRoot.id)),
                        "Own design dependency $freshDesignOwnId must remain visible in reachableFrom",
                    )
                }
            }
        }

    @Test
    fun `generate-into targets do not leak into closures while their runtimes enter when used`() =
        runBlocking<Unit> {
            checkAll(NON_LEAKAGE_ITERATIONS, arbGraphWithRoots()) { (data, roots) ->
                val languages = data.modules.filter { it.deps is LanguageDeps }
                if (languages.isEmpty()) return@checkAll

                val targetLangId = ModuleId("fresh-gen-into-target")
                val targetRuntimeId = ModuleId("fresh-gen-into-runtime")
                val targetRuntime = syntheticSolution(targetRuntimeId)
                val targetLangNoRuntime = syntheticLanguage(targetLangId)

                val baseGraph = data.toGraph()
                val baseRuntime = baseGraph.runtimeClosure(roots)
                val baseGeneration = baseGraph.generationClosure(roots)

                val withNoRuntimeData =
                    data.copy(
                        modules =
                            data.modules.map { m ->
                                if (m.deps is LanguageDeps) {
                                    m.withAddedDependencies(ModuleDeps.SCOPE_GENERATE_INTO, listOf(targetLangId))
                                } else {
                                    m
                                }
                            } + targetLangNoRuntime
                    )
                val withNoRuntimeGraph = withNoRuntimeData.toGraph()
                val mappedRoots = roots.map { withNoRuntimeData.moduleById(it.id) }

                val rt1 = withNoRuntimeGraph.runtimeClosure(mappedRoots)
                val gen1 = withNoRuntimeGraph.generationClosure(mappedRoots)
                assertClosuresUnchangedById(baseRuntime, baseGeneration, rt1, gen1)

                val freshHostLangId = ModuleId("fresh-gen-into-host")
                val probeId = ModuleId("fresh-probe-user")
                val depOnlyProbeId = ModuleId("fresh-probe-dep-only")
                val externalGenIntoId = ModuleId("fresh-gen-into-ext")
                val freshHostLang =
                    syntheticLanguage(
                        freshHostLangId,
                        dependencies =
                            scopedDependencies(
                                ModuleDeps.SCOPE_GENERATE_INTO to listOf(targetLangId, externalGenIntoId)
                            ),
                        extendedLanguages = listOf(languages.first().id),
                    )
                val probe = syntheticSolution(probeId, usedLanguages = listOf(freshHostLangId))
                val depOnlyProbe =
                    syntheticSolution(
                        depOnlyProbeId,
                        dependencies = scopedDependencies(ModuleDeps.SCOPE_DEFAULT to listOf(freshHostLangId)),
                    )
                val targetLangWithRuntime = syntheticLanguage(targetLangId, runtimes = listOf(targetRuntimeId))
                val withRuntimeGraph =
                    ModuleGraph(
                        data.modules + listOf(freshHostLang, targetLangWithRuntime, targetRuntime, probe, depOnlyProbe)
                    )

                val probeRuntime = withRuntimeGraph.runtimeClosure(listOf(probe))
                val probeGen = withRuntimeGraph.generationClosure(listOf(probe))
                val probeRuntimeIds = probeRuntime.modules.map { it.id }.toSet()
                val probeGenIds = probeGen.modules.map { it.id }.toSet()
                assertTrue(
                    targetRuntimeId in probeRuntimeIds,
                    "Runtime of generate-into target must be in runtimeClosure",
                )
                assertFalse(targetLangId in probeRuntimeIds, "generate-into target must not leak into runtimeClosure")
                assertTrue(
                    targetRuntimeId in probeGenIds,
                    "Runtime of generate-into target must be in generationClosure",
                )
                assertFalse(targetLangId in probeGenIds, "generate-into target must not leak into generationClosure")
                assertTrue(
                    externalGenIntoId in probeRuntime.external,
                    "External generate-into target must enter external when host language is used",
                )

                val depOnlyRuntime = withRuntimeGraph.runtimeClosure(listOf(depOnlyProbe))
                val depOnlyRuntimeIds = depOnlyRuntime.modules.map { it.id }.toSet()
                assertFalse(
                    targetRuntimeId in depOnlyRuntimeIds,
                    "Runtime of generate-into target must stay out of runtimeClosure when host language is only depended on",
                )
                assertFalse(
                    externalGenIntoId in depOnlyRuntime.external,
                    "External generate-into target must stay out of external when host language is only depended on",
                )
            }
        }

    @Test
    fun `adding design or generate-into for an existing runtime-scoped target does not drop it from closures`() =
        runBlocking<Unit> {
            checkAll(NON_LEAKAGE_ITERATIONS, arbGraphWithRoots()) { (data, roots) ->
                val baseGraph = data.toGraph()
                val baseRuntime = baseGraph.runtimeClosure(roots)
                val baseGeneration = baseGraph.generationClosure(roots)

                val withOverlapDesignData =
                    data.copy(
                        modules =
                            data.modules.map { module ->
                                when (val deps = module.deps) {
                                    is DevKitDeps -> module
                                    is ModelModuleDeps ->
                                        module.withAddedDependencies(
                                            ModuleDeps.SCOPE_DESIGN,
                                            runtimeDependenciesOf(deps),
                                        )
                                }
                            }
                    )
                val designGraph = withOverlapDesignData.toGraph()
                val designRoots = roots.map { withOverlapDesignData.moduleById(it.id) }
                val designRuntime = designGraph.runtimeClosure(designRoots)
                val designGeneration = designGraph.generationClosure(designRoots)
                assertClosuresUnchangedById(baseRuntime, baseGeneration, designRuntime, designGeneration)

                val withOverlapGenIntoData =
                    data.copy(
                        modules =
                            data.modules.map { module ->
                                val deps = module.deps
                                if (deps is LanguageDeps) {
                                    module.withAddedDependencies(
                                        ModuleDeps.SCOPE_GENERATE_INTO,
                                        runtimeDependenciesOf(deps),
                                    )
                                } else {
                                    module
                                }
                            }
                    )
                val genIntoGraph = withOverlapGenIntoData.toGraph()
                val genIntoRoots = roots.map { withOverlapGenIntoData.moduleById(it.id) }
                val genIntoRuntime = genIntoGraph.runtimeClosure(genIntoRoots)
                val genIntoGeneration = genIntoGraph.generationClosure(genIntoRoots)
                assertTrue(
                    genIntoRuntime.modules.map { it.id }.toSet().containsAll(baseRuntime.modules.map { it.id }),
                    "Adding generate-into for existing runtime-scoped targets must not drop modules from runtimeClosure",
                )
                assertTrue(
                    genIntoRuntime.external.containsAll(baseRuntime.external),
                    "Adding generate-into for existing runtime-scoped targets must not drop externals from runtimeClosure",
                )
                assertTrue(
                    genIntoGeneration.modules.map { it.id }.toSet().containsAll(baseGeneration.modules.map { it.id }),
                    "Adding generate-into for existing runtime-scoped targets must not drop modules from generationClosure",
                )
                assertTrue(
                    genIntoGeneration.external.containsAll(baseGeneration.external),
                    "Adding generate-into for existing runtime-scoped targets must not drop externals from generationClosure",
                )

                assertOverlappingRuntimeScopesPreserved(data, roots)
            }
        }

    private fun assertOverlappingRuntimeScopesPreserved(data: GeneratedModuleGraph, roots: List<LoadedModule>) {
        val defaultOwnId = ModuleId("fresh-overlap-default-own")
        val extendsOwnId = ModuleId("fresh-overlap-extends-own")
        val customOwnId = ModuleId("fresh-overlap-custom-own")
        val defaultExtId = ModuleId("fresh-overlap-default-ext")
        val extendsExtId = ModuleId("fresh-overlap-extends-ext")
        val customExtId = ModuleId("fresh-overlap-custom-ext")
        val hostId = ModuleId("fresh-overlap-host")
        val allOwnTargets = listOf(defaultOwnId, extendsOwnId, customOwnId)
        val allExtTargets = listOf(defaultExtId, extendsExtId, customExtId)
        val allTargets = allOwnTargets + allExtTargets

        val host =
            syntheticLanguage(
                hostId,
                dependencies =
                    scopedDependencies(
                        ModuleDeps.SCOPE_DEFAULT to listOf(defaultOwnId, defaultExtId),
                        ModuleDeps.SCOPE_EXTEND to listOf(extendsOwnId, extendsExtId),
                        "custom-runtime" to listOf(customOwnId, customExtId),
                        ModuleDeps.SCOPE_DESIGN to allTargets,
                        ModuleDeps.SCOPE_GENERATE_INTO to allTargets,
                    ),
            )
        val graph =
            ModuleGraph(
                data.modules +
                    listOf(
                        syntheticLanguage(defaultOwnId),
                        syntheticLanguage(extendsOwnId),
                        syntheticLanguage(customOwnId),
                        host,
                    )
            )

        val runtime = graph.runtimeClosure(roots + host)
        val generation = graph.generationClosure(roots + host)
        val runtimeIds = runtime.modules.map { it.id }.toSet()
        val generationIds = generation.modules.map { it.id }.toSet()

        for (ownTarget in allOwnTargets) {
            assertTrue(ownTarget in runtimeIds, "Overlapping own target $ownTarget must stay in runtimeClosure")
            assertTrue(ownTarget in generationIds, "Overlapping own target $ownTarget must stay in generationClosure")
        }
        for (extTarget in allExtTargets) {
            assertTrue(
                extTarget in runtime.external,
                "Overlapping external target $extTarget must stay in runtime external",
            )
            assertTrue(
                extTarget in generation.external,
                "Overlapping external target $extTarget must stay in generation external",
            )
        }
    }

    @Test
    fun `used and engaged languages stay out of runtimeClosure while their runtimes enter`() =
        runBlocking<Unit> {
            checkAll(NON_LEAKAGE_ITERATIONS, arbGraphWithRoots()) { (data, roots) ->
                val usedLangId = ModuleId("fresh-used-lang")
                val engagedLangId = ModuleId("fresh-engaged-lang")
                val kitLangId = ModuleId("fresh-kit-exported-lang")
                val usedRtId = ModuleId("fresh-used-rt")
                val engagedRtId = ModuleId("fresh-engaged-rt")
                val kitRtId = ModuleId("fresh-kit-rt")
                val kitId = ModuleId("fresh-imported-kit")
                val probeId = ModuleId("fresh-lang-user")

                val probe =
                    syntheticSolution(
                        probeId,
                        dependencies = scopedDependencies(ModuleDeps.SCOPE_DEFAULT to roots.take(2).map { it.id }),
                        usedLanguages = listOf(usedLangId),
                        importedDevKits = listOf(kitId),
                        engagedLanguages = listOf(engagedLangId),
                    )
                val addedModules =
                    listOf(
                        syntheticSolution(usedRtId),
                        syntheticSolution(engagedRtId),
                        syntheticSolution(kitRtId),
                        syntheticLanguage(usedLangId, runtimes = listOf(usedRtId)),
                        syntheticLanguage(engagedLangId, runtimes = listOf(engagedRtId)),
                        syntheticLanguage(kitLangId, runtimes = listOf(kitRtId)),
                        syntheticDevKit(kitId, exportedLanguages = listOf(kitLangId)),
                        probe,
                    )
                val graph = ModuleGraph(data.modules + addedModules)

                val rtIds = graph.runtimeClosure(listOf(probe)).modules.map { it.id }.toSet()
                val genIds = graph.generationClosure(listOf(probe)).modules.map { it.id }.toSet()

                for (rt in listOf(usedRtId, engagedRtId, kitRtId)) {
                    assertTrue(rt in rtIds, "Runtime $rt must enter runtimeClosure")
                }
                for (lang in listOf(usedLangId, engagedLangId, kitLangId)) {
                    assertFalse(
                        lang in rtIds,
                        "Used/engaged/devkit-exported language $lang must not leak into runtimeClosure",
                    )
                    assertTrue(
                        lang in genIds,
                        "Used/engaged/devkit-exported language $lang must enter generationClosure",
                    )
                }
            }
        }

    @Test
    fun `used languages of runtime dependencies do not leak into generationClosure`() =
        runBlocking<Unit> {
            checkAll(NON_LEAKAGE_ITERATIONS, arbGraphWithRoots()) { (data, roots) ->
                val depSolId = ModuleId("fresh-dep-sol")
                val depLangId = ModuleId("fresh-dep-used-lang")
                val depGenId = ModuleId("fresh-dep-used-lang-gen")
                val depRtId = ModuleId("fresh-dep-used-lang-rt")
                val rootSolId = ModuleId("fresh-root-depending-on-sol")

                val depSol =
                    syntheticSolution(
                        depSolId,
                        dependencies = scopedDependencies(ModuleDeps.SCOPE_DEFAULT to roots.take(2).map { it.id }),
                        usedLanguages = listOf(depLangId),
                    )
                val rootSol =
                    syntheticSolution(
                        rootSolId,
                        dependencies = scopedDependencies(ModuleDeps.SCOPE_DEFAULT to listOf(depSolId)),
                    )
                val addedModules =
                    listOf(
                        syntheticSolution(depRtId),
                        syntheticLanguage(depLangId, runtimes = listOf(depRtId), generators = listOf(depGenId)),
                        syntheticGenerator(depGenId, sourceLanguage = depLangId),
                        depSol,
                        rootSol,
                    )
                val graph = ModuleGraph(data.modules + addedModules)

                val rootGenIds = graph.generationClosure(listOf(rootSol)).modules.map { it.id }.toSet()
                assertTrue(depSolId in rootGenIds, "Direct runtime dependency $depSolId must be in generationClosure")
                assertTrue(
                    depRtId in rootGenIds,
                    "Runtime $depRtId of dependency's used language must be in generationClosure",
                )
                assertFalse(
                    depLangId in rootGenIds,
                    "Dependency's used language $depLangId must not leak into generationClosure",
                )
                assertFalse(depGenId in rootGenIds, "Dependency's used language generator $depGenId must not leak")

                val bothGenIds = graph.generationClosure(listOf(rootSol, depSol)).modules.map { it.id }.toSet()
                assertTrue(
                    depLangId in bothGenIds,
                    "Adding $depSolId to roots must pull in its used language $depLangId",
                )
                assertTrue(depGenId in bothGenIds, "Adding $depSolId to roots must pull in $depGenId")
            }
        }

    @Test
    fun `own generators, own language runtimes, and unimported devkits do not leak into closures`() =
        runBlocking<Unit> {
            checkAll(NON_LEAKAGE_ITERATIONS, arbGraphWithRoots()) { (data, roots) ->
                assertUnimportedDevKitHasNoEffect(data, roots)
                assertFreshLanguageOwnRuntimeAndGeneratorDoNotLeak(data)
                assertAttachedGeneratorNonLeakage(data, roots)
            }
        }

    private fun assertUnimportedDevKitHasNoEffect(data: GeneratedModuleGraph, roots: List<LoadedModule>) {
        val baseGraph = data.toGraph()
        val baseRuntime = baseGraph.runtimeClosure(roots)
        val baseGeneration = baseGraph.generationClosure(roots)
        val rootIds = roots.map { it.id }
        val baseReachable = baseGraph.makeOrder().reachableFrom(rootIds)

        val unusedSolId = ModuleId("fresh-unimported-kit-sol")
        val unusedKitId = ModuleId("fresh-unimported-kit")
        val ownLangIds = data.modules.filter { it.deps is LanguageDeps }.map { it.id }
        val withUnusedKit =
            ModuleGraph(
                data.modules +
                    listOf(
                        syntheticSolution(unusedSolId),
                        syntheticDevKit(
                            unusedKitId,
                            exportedLanguages = ownLangIds,
                            exportedSolutions = listOf(unusedSolId),
                        ),
                    )
            )
        assertEquals(baseRuntime.modules, withUnusedKit.runtimeClosure(roots).modules)
        assertEquals(baseRuntime.external, withUnusedKit.runtimeClosure(roots).external)
        assertEquals(baseGeneration.modules, withUnusedKit.generationClosure(roots).modules)
        assertEquals(baseGeneration.external, withUnusedKit.generationClosure(roots).external)
        assertEquals(baseReachable, withUnusedKit.makeOrder().reachableFrom(rootIds))
    }

    private fun assertFreshLanguageOwnRuntimeAndGeneratorDoNotLeak(data: GeneratedModuleGraph) {
        val fixture = withFreshLanguageFixture(data)
        val rtId = fixture.runtime.id
        val genId = fixture.generator.id
        val langId = fixture.language.id

        for (root in listOf(fixture.language, fixture.dependentSolution)) {
            val rtIds = fixture.graph.runtimeClosure(listOf(root)).modules.map { it.id }.toSet()
            val genIds = fixture.graph.generationClosure(listOf(root)).modules.map { it.id }.toSet()
            assertFalse(rtId in rtIds, "Language runtime $rtId must not leak into runtimeClosure(${root.id})")
            assertFalse(rtId in genIds, "Language runtime $rtId must not leak into generationClosure(${root.id})")
            assertFalse(genId in rtIds, "Language generator $genId must not leak into runtimeClosure(${root.id})")
            assertFalse(genId in genIds, "Language generator $genId must not leak into generationClosure(${root.id})")
        }
        val genRuntimeIds = fixture.graph.runtimeClosure(listOf(fixture.generator)).modules.map { it.id }.toSet()
        assertTrue(langId in genRuntimeIds, "Generator's runtimeClosure must include its source language $langId")
        assertTrue(rtId in genRuntimeIds, "Generator's runtimeClosure must include its source language's runtime $rtId")
    }

    private fun assertAttachedGeneratorNonLeakage(data: GeneratedModuleGraph, roots: List<LoadedModule>) {
        val language = data.modules.firstOrNull { it.deps is LanguageDeps } ?: return
        val baseGraph = data.toGraph()
        val baseRuntime = baseGraph.runtimeClosure(roots)

        val freshHelperId = ModuleId("fresh-gen-helper")
        val freshGenId = ModuleId("${language.id.value()}-fresh-gen")
        val freshGen =
            syntheticGenerator(
                id = freshGenId,
                sourceLanguage = language.id,
                file = language.file,
                dependencies = scopedDependencies(ModuleDeps.SCOPE_DEFAULT to listOf(freshHelperId)),
            )
        val withGenData =
            data.copy(
                modules =
                    data.modules.map { m ->
                        val deps = m.deps
                        if (deps is LanguageDeps && m.id == language.id) {
                            m.withLanguageEdges(generators = deps.generators() + freshGenId)
                        } else {
                            m
                        }
                    } + listOf(freshGen, syntheticSolution(freshHelperId))
            )
        val withGenGraph = withGenData.toGraph()
        val mappedRoots = roots.map { withGenData.moduleById(it.id) }

        val rtWithGen = withGenGraph.runtimeClosure(mappedRoots)
        assertEquals(baseRuntime.modules.map { it.id }, rtWithGen.modules.map { it.id })
        assertEquals(baseRuntime.external, rtWithGen.external)

        val langSelfInvoked = language.id in activeLanguagesAndGeneratorsOf(listOf(language), data, baseGraph)
        val updatedLang = withGenData.moduleById(language.id)
        val langGenClosureIds = withGenGraph.generationClosure(listOf(updatedLang)).modules.map { it.id }.toSet()
        assertEquals(
            langSelfInvoked,
            freshGenId in langGenClosureIds,
            "Generator $freshGenId enters generationClosure(${language.id}) iff ${language.id} is self-invoked",
        )
        assertEquals(
            langSelfInvoked,
            freshHelperId in langGenClosureIds,
            "Generator helper $freshHelperId enters generationClosure(${language.id}) iff ${language.id} is self-invoked",
        )
    }
}

private fun assertClosuresUnchangedById(
    expectedRuntime: ModuleClosure,
    expectedGeneration: ModuleClosure,
    actualRuntime: ModuleClosure,
    actualGeneration: ModuleClosure,
) {
    assertEquals(expectedRuntime.modules.map { it.id }, actualRuntime.modules.map { it.id })
    assertEquals(expectedRuntime.external, actualRuntime.external)
    assertEquals(expectedGeneration.modules.map { it.id }, actualGeneration.modules.map { it.id })
    assertEquals(expectedGeneration.external, actualGeneration.external)
}
