package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.modelparser.DevKit
import com.specificlanguages.mps.modelparser.Generator
import com.specificlanguages.mps.modelparser.Language
import com.specificlanguages.mps.modelparser.ModelModule
import com.specificlanguages.mps.modelparser.ModuleDescriptor
import com.specificlanguages.mps.modelparser.ModuleId
import com.specificlanguages.mps.modelparser.Solution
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
    /**
     * **Property:** Adding `design`-scoped dependencies (pointing to both a fresh unreferenced **own module** and a
     * fresh **external module** ID) to every non-devkit module changes neither `runtimeClosure` nor `generationClosure`
     * (for either own modules or external IDs), while the own `design` target *does* enter `reachableFrom`.
     *
     * **Why it matters:** In MPS, `design` dependencies (`SDependencyScope.DESIGN`) exist solely to order generator
     * priorities and are left off the classpath (`CLDependencies`). Pulling them into closures would bloat **make
     * task** inputs and cause spurious Gradle cache misses whenever an unrelated generator changes.
     *
     * **Bugs caught:** Dropping `SCOPE_DESIGN` from `NON_RUNTIME_DEPENDENCY_SCOPES` in `runtimeNeeds`, leaking own or
     * external `design` targets into `generationClosure` / `closure.external`, or mistakenly excluding `design`
     * dependencies from `makeOrderEdgesOf`.
     */
    @Test
    fun `adding design dependencies changes neither runtimeClosure nor generationClosure`() =
        runBlocking<Unit> {
            checkAll(NON_LEAKAGE_ITERATIONS, arbGraphWithRoots()) { (data, roots) ->
                val originalGraph = data.toGraph()
                val originalRuntime = originalGraph.runtimeClosure(roots)
                val originalGeneration = originalGraph.generationClosure(roots)

                val freshDesignOwnId = ModuleId("fresh-design-own")
                val freshDesignExtId = ModuleId("fresh-design-ext")
                val freshDesignOwn = syntheticSolution(freshDesignOwnId)
                val newDesign = listOf(freshDesignOwnId, freshDesignExtId)

                val perturbedData =
                    data.copy(
                        modules =
                            data.modules.map { module ->
                                when (module) {
                                    is DevKit -> module
                                    is ModelModule ->
                                        module.withAddedDependencies(ModuleDescriptor.SCOPE_DESIGN, newDesign)
                                }
                            } + freshDesignOwn
                    )
                val perturbedGraph = perturbedData.toGraph()
                val perturbedRoots = roots.map { perturbedData.moduleById(it.id()) }

                val perturbedRuntime = perturbedGraph.runtimeClosure(perturbedRoots)
                val perturbedGeneration = perturbedGraph.generationClosure(perturbedRoots)

                assertClosuresUnchangedById(originalRuntime, originalGeneration, perturbedRuntime, perturbedGeneration)

                val nonDevKitRoot = perturbedRoots.firstOrNull { it is ModelModule }
                if (nonDevKitRoot != null) {
                    assertTrue(
                        freshDesignOwnId in perturbedGraph.reachableFrom(listOf(nonDevKitRoot.id())),
                        "Own design dependency $freshDesignOwnId must remain visible in reachableFrom",
                    )
                }
            }
        }

    /**
     * **Property:** Adding a `generate-into` dependency from a language `L` to a fresh target language `T` does not
     * pull `T` itself into `runtimeClosure` or `generationClosure`; however, if `T` declares a runtime solution `RT`
     * and a root uses `L`, then `RT` enters both closures while `T` itself still stays out.
     *
     * **Why it matters:** In MPS (`LanguageModuleScanner.walkRuntimeModules`), a `generate-into` edge tells MPS that
     * code generated from `L` needs `T`'s runtimes at runtime, *not* that `L` loads `T` itself. Including `T` would
     * over-load languages and cause unnecessary cache invalidations; omitting `RT` would break compilation of code
     * generated from `L`.
     *
     * **Bugs caught:** Failing to exclude `SCOPE_GENERATE_INTO` in `runtimeNeeds`, or failing to walk
     * `dependencies(SCOPE_GENERATE_INTO)` inside `runtimesOf`.
     */
    @Test
    fun `generate-into targets do not leak into closures while their runtimes enter when used`() =
        runBlocking<Unit> {
            checkAll(NON_LEAKAGE_ITERATIONS, arbGraphWithRoots()) { (data, roots) ->
                val languages = data.modules.filterIsInstance<Language>()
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
                                when (m) {
                                    is Language ->
                                        m.withAddedDependencies(
                                            ModuleDescriptor.SCOPE_GENERATE_INTO,
                                            listOf(targetLangId),
                                        )
                                    is Generator,
                                    is Solution,
                                    is DevKit -> m
                                }
                            } + targetLangNoRuntime
                    )
                val withNoRuntimeGraph = withNoRuntimeData.toGraph()
                val mappedRoots = roots.map { withNoRuntimeData.moduleById(it.id()) }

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
                                ModuleDescriptor.SCOPE_GENERATE_INTO to listOf(targetLangId, externalGenIntoId)
                            ),
                        extendedLanguages = listOf(languages.first().id()),
                    )
                val probe = syntheticSolution(probeId)
                val depOnlyProbe =
                    syntheticSolution(
                        depOnlyProbeId,
                        dependencies = scopedDependencies(ModuleDescriptor.SCOPE_DEFAULT to listOf(freshHostLangId)),
                    )
                val targetLangWithRuntime = syntheticLanguage(targetLangId, runtimes = listOf(targetRuntimeId))
                val withRuntimeGraph =
                    ModuleGraph(
                        data.modules + listOf(freshHostLang, targetLangWithRuntime, targetRuntime, probe, depOnlyProbe),
                        data.imports + (probeId to modelImports(languages = listOf(freshHostLangId))),
                    )

                val probeRuntime = withRuntimeGraph.runtimeClosure(listOf(probe))
                val probeGen = withRuntimeGraph.generationClosure(listOf(probe))
                val probeRuntimeIds = probeRuntime.modules.map { it.id() }.toSet()
                val probeGenIds = probeGen.modules.map { it.id() }.toSet()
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
                val depOnlyRuntimeIds = depOnlyRuntime.modules.map { it.id() }.toSet()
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

    /**
     * **Property:** Adding a `design` or `generate-into` entry for a target that already has a runtime-scoped
     * dependency (`default`, `extends`, or an unknown custom scope) never drops that target from `runtimeClosure` or
     * `generationClosure`:
     * 1. Duplicating every non-devkit module's existing runtime-scoped targets into `design` changes neither
     *    `runtimeClosure` nor `generationClosure` (for both **own modules** and **external module** IDs).
     * 2. Duplicating every language's existing runtime-scoped targets into `generate-into` never removes any own module
     *    or external ID from `runtimeClosure` or `generationClosure`.
     * 3. On a fresh language declaring own and external targets under `default`, `extends`, and a custom scope, also
     *    listing those same targets under `design` and `generate-into` keeps every one of them in `runtimeClosure` and
     *    `generationClosure`.
     *
     * **Why it matters:** MPS module descriptors can list the same target module under multiple scopes (for example,
     * both `default`/`extends` and `design` or `generate-into`). Scope exclusion must filter by scope entry rather than
     * subtracting target IDs across scopes, or runtime dependencies silently disappear from **make tasks** and
     * `buildSolutions` exports.
     *
     * **Bugs caught:** Subtracting `design` / `generate-into` target IDs from `allDependencies()` instead of filtering
     * `dependencies` by scope, or dropping `extends` / unknown custom scopes from runtime needs.
     */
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
                                when (module) {
                                    is DevKit -> module
                                    is ModelModule ->
                                        module.withAddedDependencies(
                                            ModuleDescriptor.SCOPE_DESIGN,
                                            runtimeDependenciesOf(module),
                                        )
                                }
                            }
                    )
                val designGraph = withOverlapDesignData.toGraph()
                val designRoots = roots.map { withOverlapDesignData.moduleById(it.id()) }
                val designRuntime = designGraph.runtimeClosure(designRoots)
                val designGeneration = designGraph.generationClosure(designRoots)
                assertClosuresUnchangedById(baseRuntime, baseGeneration, designRuntime, designGeneration)

                val withOverlapGenIntoData =
                    data.copy(
                        modules =
                            data.modules.map { module ->
                                when (module) {
                                    is Language ->
                                        module.withAddedDependencies(
                                            ModuleDescriptor.SCOPE_GENERATE_INTO,
                                            runtimeDependenciesOf(module),
                                        )
                                    is Generator,
                                    is Solution,
                                    is DevKit -> module
                                }
                            }
                    )
                val genIntoGraph = withOverlapGenIntoData.toGraph()
                val genIntoRoots = roots.map { withOverlapGenIntoData.moduleById(it.id()) }
                val genIntoRuntime = genIntoGraph.runtimeClosure(genIntoRoots)
                val genIntoGeneration = genIntoGraph.generationClosure(genIntoRoots)
                assertTrue(
                    genIntoRuntime.modules.map { it.id() }.toSet().containsAll(baseRuntime.modules.map { it.id() }),
                    "Adding generate-into for existing runtime-scoped targets must not drop modules from runtimeClosure",
                )
                assertTrue(
                    genIntoRuntime.external.containsAll(baseRuntime.external),
                    "Adding generate-into for existing runtime-scoped targets must not drop externals from runtimeClosure",
                )
                assertTrue(
                    genIntoGeneration.modules
                        .map { it.id() }
                        .toSet()
                        .containsAll(baseGeneration.modules.map { it.id() }),
                    "Adding generate-into for existing runtime-scoped targets must not drop modules from generationClosure",
                )
                assertTrue(
                    genIntoGeneration.external.containsAll(baseGeneration.external),
                    "Adding generate-into for existing runtime-scoped targets must not drop externals from generationClosure",
                )

                assertOverlappingRuntimeScopesPreserved(data, roots)
            }
        }

    private fun assertOverlappingRuntimeScopesPreserved(data: GeneratedModuleGraph, roots: List<ModuleDescriptor>) {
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
                        ModuleDescriptor.SCOPE_DEFAULT to listOf(defaultOwnId, defaultExtId),
                        ModuleDescriptor.SCOPE_EXTENDS to listOf(extendsOwnId, extendsExtId),
                        "custom-runtime" to listOf(customOwnId, customExtId),
                        ModuleDescriptor.SCOPE_DESIGN to allTargets,
                        ModuleDescriptor.SCOPE_GENERATE_INTO to allTargets,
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
                    ),
                data.imports,
            )

        val runtime = graph.runtimeClosure(roots + host)
        val generation = graph.generationClosure(roots + host)
        val runtimeIds = runtime.modules.map { it.id() }.toSet()
        val generationIds = generation.modules.map { it.id() }.toSet()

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

    /**
     * **Property:** Languages that a module uses (directly or via an imported devkit) or engages on generation do not
     * enter `runtimeClosure` — only their runtimes do — whereas those languages *do* enter `generationClosure`.
     *
     * **Why it matters:** At runtime (for example, in the published `buildSolutions` variant), generated code executes
     * against a used language's runtime solutions rather than the language definition itself. Leaking used or engaged
     * languages into `runtimeClosure` pulls whole language modules (and their transitive dependencies) into runtime
     * classpaths and exports.
     *
     * **Bugs caught:** Adding used/engaged languages or devkit-exported languages directly into `runtimeNeeds` instead
     * of following only their runtimes via `runtimesOf`.
     */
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
                        dependencies =
                            scopedDependencies(ModuleDescriptor.SCOPE_DEFAULT to roots.take(2).map { it.id() }),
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
                val graph =
                    ModuleGraph(
                        data.modules + addedModules,
                        data.imports +
                            (probeId to
                                modelImports(
                                    languages = listOf(usedLangId),
                                    devKits = listOf(kitId),
                                    engagedLanguages = listOf(engagedLangId),
                                )),
                    )

                val rtIds = graph.runtimeClosure(listOf(probe)).modules.map { it.id() }.toSet()
                val genIds = graph.generationClosure(listOf(probe)).modules.map { it.id() }.toSet()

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

    /**
     * **Property:** A `default` dependency's own used languages do not leak into `generationClosure(roots)`: if a root
     * depends on a fresh solution `D` whose models use a fresh language `L_D` (with generator `G_D` and runtime
     * `RT_D`), then `D` and `RT_D` enter `generationClosure(roots)`, whereas `L_D` and `G_D` stay out (and only appear
     * if `D` itself is added to the roots of `generationClosure`).
     *
     * **Why it matters:** This is why `generationClosure` is intentionally *not* self-idempotent: when a **make task**
     * generates `roots`, upstream dependencies like `D` have already been made by earlier **make tasks** and are only
     * loaded at runtime, not regenerated. Pulling `L_D` and `G_D` into `generationClosure(roots)` would bloat **make
     * task** inputs and trigger cascading cache misses whenever an upstream dependency's authoring language changes.
     *
     * **Bugs caught:** Accidentally expanding `usedAndEngagedLanguages` of transitively reached runtime dependencies in
     * `generationClosure` (making `generationClosure` overly broad / self-idempotent).
     */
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
                        dependencies =
                            scopedDependencies(ModuleDescriptor.SCOPE_DEFAULT to roots.take(2).map { it.id() }),
                    )
                val rootSol =
                    syntheticSolution(
                        rootSolId,
                        dependencies = scopedDependencies(ModuleDescriptor.SCOPE_DEFAULT to listOf(depSolId)),
                    )
                val addedModules =
                    listOf(
                        syntheticSolution(depRtId),
                        syntheticLanguage(depLangId, runtimes = listOf(depRtId), generators = listOf(depGenId)),
                        syntheticGenerator(depGenId, sourceLanguage = depLangId),
                        depSol,
                        rootSol,
                    )
                val graph =
                    ModuleGraph(
                        data.modules + addedModules,
                        data.imports + (depSolId to modelImports(languages = listOf(depLangId))),
                    )

                val rootGenIds = graph.generationClosure(listOf(rootSol)).modules.map { it.id() }.toSet()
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

                val bothGenIds = graph.generationClosure(listOf(rootSol, depSol)).modules.map { it.id() }.toSet()
                assertTrue(
                    depLangId in bothGenIds,
                    "Adding $depSolId to roots must pull in its used language $depLangId",
                )
                assertTrue(depGenId in bothGenIds, "Adding $depSolId to roots must pull in $depGenId")
            }
        }

    /**
     * **Property:** Non-leakage of a language's own generators, a language's own runtimes, and unimported devkits:
     * 1. Attaching a fresh generator `G_new` (with its own dependencies) to a language `L` never changes
     *    `runtimeClosure(roots)` for any roots of the original graph, and `G_new` enters `generationClosure(listOf(L))`
     *    **if and only if** generating `L` transitively invokes `L` itself.
     * 2. A fresh language `L_fresh` with its own runtime `RT_fresh` and generator `G_fresh` (and a solution depending
     *    on `L_fresh` without using/engaging it) does not pull `RT_fresh` or `G_fresh` into `runtimeClosure` or
     *    `generationClosure` — whereas `G_fresh`'s own `runtimeClosure` *does* include `L_fresh` and `RT_fresh`.
     * 3. Adding an unimported devkit `K` that exports languages of the graph and a fresh solution changes neither
     *    `runtimeClosure`, `generationClosure`, nor `reachableFrom`.
     *
     * **Why it matters:** Generators are made in separate **make tasks** from their languages, and a language is not
     * coupled to its own runtime at load or generation time (preventing cycles with runtime solutions). Likewise, MPS
     * does not infer devkits from used languages — only devkits explicitly imported by models count.
     *
     * **Bugs caught:** Treating `language.generators()` or `language.runtimes()` as dependencies of the language
     * itself, unconditionally including a language's generators in `generationClosure(listOf(lang))`, or re-introducing
     * devkit inference from exported languages.
     */
    @Test
    fun `own generators, own language runtimes, and unimported devkits do not leak into closures`() =
        runBlocking<Unit> {
            checkAll(NON_LEAKAGE_ITERATIONS, arbGraphWithRoots()) { (data, roots) ->
                assertUnimportedDevKitHasNoEffect(data, roots)
                assertFreshLanguageOwnRuntimeAndGeneratorDoNotLeak(data)
                assertAttachedGeneratorNonLeakage(data, roots)
            }
        }

    private fun assertUnimportedDevKitHasNoEffect(data: GeneratedModuleGraph, roots: List<ModuleDescriptor>) {
        val baseGraph = data.toGraph()
        val baseRuntime = baseGraph.runtimeClosure(roots)
        val baseGeneration = baseGraph.generationClosure(roots)
        val rootIds = roots.map { it.id() }
        val baseReachable = baseGraph.reachableFrom(rootIds)

        val unusedSolId = ModuleId("fresh-unimported-kit-sol")
        val unusedKitId = ModuleId("fresh-unimported-kit")
        val ownLangIds = data.modules.filterIsInstance<Language>().map { it.id() }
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
                    ),
                data.imports,
            )
        assertEquals(baseRuntime.modules, withUnusedKit.runtimeClosure(roots).modules)
        assertEquals(baseRuntime.external, withUnusedKit.runtimeClosure(roots).external)
        assertEquals(baseGeneration.modules, withUnusedKit.generationClosure(roots).modules)
        assertEquals(baseGeneration.external, withUnusedKit.generationClosure(roots).external)
        assertEquals(baseReachable, withUnusedKit.reachableFrom(rootIds))
    }

    private fun assertFreshLanguageOwnRuntimeAndGeneratorDoNotLeak(data: GeneratedModuleGraph) {
        val fixture = withFreshLanguageFixture(data)
        val rtId = fixture.runtime.id()
        val genId = fixture.generator.id()
        val langId = fixture.language.id()

        for (root in listOf(fixture.language, fixture.dependentSolution)) {
            val rtIds = fixture.graph.runtimeClosure(listOf(root)).modules.map { it.id() }.toSet()
            val genIds = fixture.graph.generationClosure(listOf(root)).modules.map { it.id() }.toSet()
            assertFalse(rtId in rtIds, "Language runtime $rtId must not leak into runtimeClosure(${root.id()})")
            assertFalse(rtId in genIds, "Language runtime $rtId must not leak into generationClosure(${root.id()})")
            assertFalse(genId in rtIds, "Language generator $genId must not leak into runtimeClosure(${root.id()})")
            assertFalse(genId in genIds, "Language generator $genId must not leak into generationClosure(${root.id()})")
        }
        val genRuntimeIds = fixture.graph.runtimeClosure(listOf(fixture.generator)).modules.map { it.id() }.toSet()
        assertTrue(langId in genRuntimeIds, "Generator's runtimeClosure must include its source language $langId")
        assertTrue(rtId in genRuntimeIds, "Generator's runtimeClosure must include its source language's runtime $rtId")
    }

    private fun assertAttachedGeneratorNonLeakage(data: GeneratedModuleGraph, roots: List<ModuleDescriptor>) {
        val language = data.modules.filterIsInstance<Language>().firstOrNull() ?: return
        val baseGraph = data.toGraph()
        val baseRuntime = baseGraph.runtimeClosure(roots)

        val freshHelperId = ModuleId("fresh-gen-helper")
        val freshGenId = ModuleId("${language.id().value()}-fresh-gen")
        val freshGen =
            syntheticGenerator(
                id = freshGenId,
                sourceLanguage = language.id(),
                file = language.file(),
                dependencies = scopedDependencies(ModuleDescriptor.SCOPE_DEFAULT to listOf(freshHelperId)),
            )
        val withGenData =
            data.copy(
                modules =
                    data.modules.map { m ->
                        if (m is Language && m.id() == language.id()) {
                            m.withEdges(generators = m.generators() + freshGenId)
                        } else {
                            m
                        }
                    } + listOf(freshGen, syntheticSolution(freshHelperId))
            )
        val withGenGraph = withGenData.toGraph()
        val mappedRoots = roots.map { withGenData.moduleById(it.id()) }

        val rtWithGen = withGenGraph.runtimeClosure(mappedRoots)
        assertEquals(baseRuntime.modules.map { it.id() }, rtWithGen.modules.map { it.id() })
        assertEquals(baseRuntime.external, rtWithGen.external)

        val langSelfInvoked = language.id() in activeLanguagesAndGeneratorsOf(listOf(language), data, baseGraph)
        val updatedLang = withGenData.moduleById(language.id())
        val langGenClosureIds = withGenGraph.generationClosure(listOf(updatedLang)).modules.map { it.id() }.toSet()
        assertEquals(
            langSelfInvoked,
            freshGenId in langGenClosureIds,
            "Generator $freshGenId enters generationClosure(${language.id()}) iff ${language.id()} is self-invoked",
        )
        assertEquals(
            langSelfInvoked,
            freshHelperId in langGenClosureIds,
            "Generator helper $freshHelperId enters generationClosure(${language.id()}) iff ${language.id()} is self-invoked",
        )
    }
}

private fun assertClosuresUnchangedById(
    expectedRuntime: ModuleClosure,
    expectedGeneration: ModuleClosure,
    actualRuntime: ModuleClosure,
    actualGeneration: ModuleClosure,
) {
    assertEquals(expectedRuntime.modules.map { it.id() }, actualRuntime.modules.map { it.id() })
    assertEquals(expectedRuntime.external, actualRuntime.external)
    assertEquals(expectedGeneration.modules.map { it.id() }, actualGeneration.modules.map { it.id() })
    assertEquals(expectedGeneration.external, actualGeneration.external)
}
