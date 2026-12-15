package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.modelparser.DevKit
import com.specificlanguages.mps.modelparser.Generator
import com.specificlanguages.mps.modelparser.Language
import com.specificlanguages.mps.modelparser.ModelLanguageImports
import com.specificlanguages.mps.modelparser.ModelModule
import com.specificlanguages.mps.modelparser.ModuleDescriptor
import com.specificlanguages.mps.modelparser.ModuleId
import com.specificlanguages.mps.modelparser.Solution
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
    /**
     * **Property:** Splitting an **own module** graph into an upstream **Gradle project** `A` and a downstream **Gradle
     * project** `B` (with no references from `A` into `B`) preserves `generationClosure(roots)` and
     * `runtimeClosure(roots)` for roots in `B`:
     * - `B`'s local closure matches the `B`-projection of the combined closure exactly.
     * - Resolving every **module ID** in `B`'s `external` set through `A.exportClosure` (and leaving remaining IDs as
     *   external) produces a superset of both the combined closure's own modules and its external IDs, never contains
     *   any root or own module ID of `A ∪ B` in the external set, and places any extra modules strictly in `A`.
     * - Whenever every boundary module referenced in `A` is a [Solution], split resolution matches the combined closure
     *   **exactly** for both own modules and external IDs.
     *
     * Note on intentional over-approximation: when `B` references a [Language], [Generator], or [DevKit] in `A` only at
     * runtime or via `generate-into`, `A.exportClosure` still includes its active languages, generators, and transitive
     * runtimes because per-module variants are keyed solely by **module ID** rather than how the consumer references
     * the module.
     *
     * **Why it matters:** Cross-project **make tasks** load upstream **Gradle project** modules through per-module
     * variants (`ModuleVariantPlan`, built from `exportClosure`) instead of loading a single combined module graph. Any
     * missing module or forwarded external ID breaks compilation, generation, or execution-time external module checks.
     *
     * **Bugs caught:** Omitting `exportClosure` branches for [Language]/[Generator]/[DevKit], dropping transitive
     * external IDs during upstream variant resolution, leaking root modules back into closures, or failing to forward
     * `generate-into` / `external-templates` / devkit exports across **Gradle project** boundaries.
     */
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
                        combinedClosure.modules.filter { it.id() in bIds }.toSet(),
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
                        (splitModules - combinedClosure.modules.toSet()).all { it.id() in aIds },
                        "$name: any conservative extra modules must come strictly from upstream A",
                    )

                    val solutionOnlyBoundary =
                        (localClosure.external intersect aIds).all { upstream.module(it) is Solution }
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

    /**
     * **Property:** In a chain of three **Gradle projects** `C -> B -> A` (where `C` may reference `B` only or both `B`
     * and `A`, `B` may reference `A`, and no upstream **Gradle project** references a downstream one):
     * - Resolving `C`'s local closure (`generationClosure` or `runtimeClosure`) through `B.exportClosure` with
     *   transitive forwarding of `B`'s `external` IDs into `A.exportClosure` covers the combined 3-Gradle-project
     *   closure's own modules and external IDs, keeps `C`'s local projection exact, excludes roots, and keeps external
     *   IDs disjoint from `A ∪ B ∪ C`.
     * - For every module `m` in `B`, resolving `B.exportClosure(m)` + forwarding into `A.exportClosure` matches `B`
     *   modules of `(A ∪ B).exportClosure(m)` exactly and covers all `A ∪ B` modules and external IDs outside `A ∪ B`.
     *
     * **Why it matters:** Cross-project variant forwarding (`registerModuleOutputsVariants`) forwards upstream
     * `module-outputs` artifacts lazily across `api` and `embedded` **Gradle project dependencies**
     * (`forwardedModuleArtifacts`) using `exportClosure.external`. A forwarding gap in middle **Gradle project** `B`
     * silently starves downstream **Gradle project** `C` of transitive modules in `A` or external libraries.
     *
     * **Bugs caught:** Failing to propagate external IDs through `exportClosure` (e.g. `DevKit.extendedDevKits`,
     * `Language.extendedLanguages`, `SCOPE_GENERATE_INTO`, `external-templates`, or `usedAndEngagedLanguages`
     * runtimes), or losing transitive `exportClosure` soundness when intermediate **Gradle project** `B` hides modules
     * in `A`.
     */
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
                        combinedClosure.modules.filter { it.id() in cIds }.toSet(),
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
                        (splitModules - combinedClosure.modules.toSet()).all { it.id() in aIds || it.id() in bIds },
                        "$name: extra modules in 3-project split must come only from A or B",
                    )
                }

                for (module in partition.tierModules(1)) {
                    val combinedABExport = combinedAB.exportClosure(module)
                    val bExport = projectB.exportClosure(module)
                    val (forwardedModules, forwardedExternal) =
                        resolveAgainstUpstream(bExport.modules, bExport.external, projectA)

                    assertEquals(
                        combinedABExport.modules.filter { it.id() in bIds }.toSet(),
                        bExport.modules.toSet(),
                        "B.exportClosure(${module.id()}) must match B-projection of (A ∪ B).exportClosure",
                    )
                    assertTrue(
                        combinedABExport.modules.toSet().all { it in forwardedModules },
                        "Forwarded B->A exportClosure(${module.id()}) must cover (A ∪ B).exportClosure",
                    )
                    assertTrue(
                        combinedABExport.external.all { it in forwardedExternal },
                        "Forwarded external IDs for ${module.id()} must cover (A ∪ B) external IDs",
                    )
                    assertTrue(
                        forwardedExternal.none { it in aIds || it in bIds },
                        "Forwarded external IDs for ${module.id()} must not include A or B modules",
                    )
                }
            }
        }

    /**
     * **Property:** When cross-project references from downstream **Gradle project** `B` into upstream **Gradle
     * project** `A` target only [Solution]s (while `A` and `B` internally still contain languages, generators, devkits,
     * cycles, and scoped dependencies), split-graph resolution via `A.exportClosure` equals the combined
     * `generationClosure` and `runtimeClosure` **exactly** — both for own modules and for external IDs.
     *
     * **Why it matters:** Unlike languages and devkits, a [Solution] has a single canonical export semantics (its
     * runtime closure plus itself), so `exportClosure` must introduce zero over-approximation across solution-only
     * **Gradle project** boundaries.
     *
     * **Bugs caught:** Pulling extra non-runtime dependencies, generators, or unused language runtimes into
     * `exportClosure(Solution)` or failing to forward external IDs out of upstream `A` solutions.
     */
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

    /**
     * **Property:** For every [Language] or [DevKit] `m`, `exportClosure(m)` contains `generationClosure(consumer)` of
     * a downstream consumer [Solution] whose models import `m` (both own modules and external IDs), and becomes **exact
     * equality** once `external-templates` edges are removed from generators.
     *
     * **Why it matters:** This bounds `exportClosure`'s over-approximation tightly: the *only* difference between
     * `exportClosure(m)` and a real downstream consumer's `generationClosure` is collecting transitive
     * `extendedLanguages` / `generate-into` runtimes of `external-templates` generators' source languages.
     *
     * **Bugs caught:** Missing active generator/runtime dependencies in `exportClosure` (containment failure) or
     * pulling unrelated modules beyond active generation + `external-templates` source-language runtimes (precision
     * regression in the stripped equality check).
     */
    @Test
    fun `exportClosure of a language or devkit matches a consumer generationClosure up to external-template runtimes`() =
        runBlocking<Unit> {
            checkAll(EXPORT_CLOSURE_ITERATIONS, arbModuleGraph()) { data ->
                val graph = data.toGraph()
                val strippedData =
                    data.copy(
                        modules =
                            data.modules.map { module ->
                                when (module) {
                                    is Generator -> module.withEdges(externalTemplateGenerators = emptyList())
                                    is Language,
                                    is Solution,
                                    is DevKit -> module
                                }
                            }
                    )
                val strippedGraph = strippedData.toGraph()

                for (module in data.modules) {
                    val consumerImports =
                        when (module) {
                            is Language -> modelImports(languages = listOf(module.id()))
                            is DevKit -> modelImports(devKits = listOf(module.id()))
                            is Solution,
                            is Generator -> continue
                        }
                    val fullExport = graph.exportClosure(module)
                    val fullConsumer = consumerGenerationClosure(data, module.id(), consumerImports)
                    assertTrue(
                        fullConsumer.modules.all { it in fullExport.modules },
                        "exportClosure(${module.id()}) must contain consumer generationClosure modules",
                    )
                    assertTrue(
                        fullConsumer.external.all { it in fullExport.external },
                        "exportClosure(${module.id()}) must contain consumer generationClosure external IDs",
                    )

                    val strippedModule = strippedData.moduleById(module.id())
                    val strippedExport = strippedGraph.exportClosure(strippedModule)
                    val strippedConsumer = consumerGenerationClosure(strippedData, module.id(), consumerImports)
                    assertEquals(
                        strippedConsumer.modules,
                        strippedExport.modules,
                        "Without external-templates, exportClosure(${module.id()}) must equal consumer generationClosure",
                    )
                    assertEquals(
                        strippedConsumer.external,
                        strippedExport.external,
                        "Without external-templates, exportClosure(${module.id()}).external must equal consumer external",
                    )
                }
            }
        }

    /**
     * **Property:** For every **own module** `m`, `exportClosure(m)`:
     * - includes `m` itself;
     * - contains no duplicates, is sorted by `(file, id)`, and has `files` equal to the distinct descriptor files of
     *   `modules` in order;
     * - contains no **own module** ID in `external` (external-ID purity);
     * - is closed under `runtimeClosure` (`runtimeClosure(exported.modules)` yields empty `modules` and `external ⊆
     *   exported.external`);
     * - is invariant to the order of modules passed to [ModuleGraph].
     *
     * **Why it matters:** `ModuleVariantPlan` exposes `exported.files` and `sourcesOf(exported.modules)` directly as
     * variant artifacts. Missing `m` itself, unclosed runtime dependencies, duplicate descriptors, or unstable sorting
     * causes missing modules or non-deterministic task/variant outputs.
     *
     * **Bugs caught:** Excluding root `m` (as `runtimeClosure` does), omitting `runtimeClosure` closure over runtimes
     * or generators, leaking own IDs into `external`, or sensitivity to input list ordering.
     */
    @Test
    fun `exportClosure satisfies self-inclusion, runtime-closedness, sorting, deduplication, purity, and order-invariance`() =
        runBlocking<Unit> {
            checkAll(EXPORT_CLOSURE_ITERATIONS, arbModuleGraph(), Arb.long()) { data, seed ->
                val graph = data.toGraph()
                val shuffled = data.toGraph(data.modules.shuffled(Random(seed)))

                for (module in data.modules) {
                    val exported = graph.exportClosure(module)
                    assertTrue(module in exported.modules, "exportClosure(${module.id()}) must include itself")
                    assertClosureSortedAndUnique(exported, "exportClosure(${module.id()})")
                    assertExternalIdsPure(graph, exported, "exportClosure(${module.id()})")

                    val reClosed = graph.runtimeClosure(exported.modules)
                    assertEquals(
                        emptyList<ModuleDescriptor>(),
                        reClosed.modules,
                        "exportClosure(${module.id()}) must be runtime-closed",
                    )
                    assertTrue(
                        reClosed.external.all { it in exported.external },
                        "runtimeClosure of exportClosure(${module.id()}) must not discover new external IDs",
                    )

                    val fromShuffled = shuffled.exportClosure(module)
                    assertEquals(exported.modules, fromShuffled.modules)
                    assertEquals(exported.external, fromShuffled.external)
                    assertEquals(exported.files, fromShuffled.files)
                }
            }
        }

    /**
     * **Property:** `exportClosure` enforces subtype-specific reachability for [Solution], [Language], [Generator], and
     * [DevKit] (recording missing target IDs in `external`):
     * - [Solution]: exact match with `{m} ∪ runtimeClosure(listOf(m))`.
     * - [Language]: covers extended language chain, all owned generators, active languages/generators of those
     *   generators, and transitive runtimes (`extendedLanguages` + `generate-into`) of all those languages and
     *   generators' `sourceLanguage`s.
     * - [Generator]: covers `sourceLanguage`, transitive runtimes of `sourceLanguage`, `usedAndEngagedLanguages` of the
     *   generator (with extended languages, generators, and runtimes), and `externalTemplateGenerators` (with their
     *   transitive active languages/generators and source-language runtimes).
     * - [DevKit]: covers transitively extended devkits, their exported solutions, and their exported languages (with
     *   active generators and transitive runtimes).
     *
     * **Why it matters:** Every MPS module kind exposes a distinct contract to downstream **Gradle projects** —
     * compiling against solutions, importing languages, extending generators via `external-templates`, or importing
     * devkits.
     *
     * **Bugs caught:** Handling only `Language` and forgetting `Generator` `sourceLanguage` runtimes, omitting
     * `extendedDevKits` traversal, or failing to expand `languagesAndGeneratorsOf` from devkit exports.
     */
    @Test
    fun `exportClosure enforces subtype behavior for Solution, Language, Generator, and DevKit`() =
        runBlocking<Unit> {
            checkAll(EXPORT_CLOSURE_ITERATIONS, arbModuleGraph()) { data ->
                val graph = data.toGraph()
                for (module in data.modules) {
                    val exported = graph.exportClosure(module)
                    val exportedIds = exported.modules.map { it.id() }.toSet()

                    fun assertCovered(id: ModuleId, reason: String) {
                        val present = if (graph.module(id) != null) id in exportedIds else id in exported.external
                        assertTrue(present, "Expected $id ($reason) in exportClosure(${module.id()})")
                    }

                    when (module) {
                        is Solution -> {
                            val rt = graph.runtimeClosure(listOf(module))
                            val expectedModules =
                                (listOf(module) + rt.modules).sortedWith(compareBy({ it.file() }, { it.id() }))
                            assertEquals(expectedModules, exported.modules)
                            assertEquals(rt.external, exported.external)
                        }
                        is Language ->
                            assertLanguageOrGeneratorExported(
                                listOf(module.id()),
                                data,
                                graph,
                                exported.external,
                                ::assertCovered,
                            )
                        is Generator -> {
                            assertCovered(module.sourceLanguage(), "sourceLanguage of generator ${module.id()}")
                            assertLanguageRuntimesCovered(
                                module.sourceLanguage(),
                                graph,
                                exported.external,
                                ::assertCovered,
                                "for exportClosure(${module.id()})",
                            )
                            assertLanguageOrGeneratorExported(
                                listOf(module.id()),
                                data,
                                graph,
                                exported.external,
                                ::assertCovered,
                            )
                        }
                        is DevKit -> {
                            val devKits = collectExtendedDevKits(listOf(module.id()), graph, ::assertCovered)
                            for (kit in devKits) {
                                for (solId in kit.exportedSolutions()) {
                                    assertCovered(solId, "solution exported by devkit ${kit.id()}")
                                }
                            }
                            assertLanguageOrGeneratorExported(
                                devKits.flatMap { it.exportedLanguages() },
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

    /**
     * **Property:** `exportClosure` adheres to MPS exclusion rules under graph perturbations:
     * 1. Adding `design`-scoped dependencies (own and external) to every [ModelModule] changes no original module's
     *    `exportClosure`.
     * 2. Adding a `generate-into` dependency from a [Language] `L` to a fresh target language `T` (with runtime `TR`
     *    and generator `TG`) pulls `TR` into `exportClosure(L)` while keeping `T` and `TG` out.
     * 3. Attaching `withFreshLanguageFixture(data)` plus a `metaLang` (with `metaGen` and `metaRt`) imported by
     *    `freshLanguage` and a `siblingGen` on `freshLanguage`:
     *     - leaves every original module's `exportClosure` unchanged;
     *     - keeps `freshRuntime` and both generators out of `exportClosure(dependentSolution)`;
     *     - pulls `metaRt` into `exportClosure(freshLanguage)` while keeping `metaLang` and `metaGen` out;
     *     - keeps `siblingGen` out of `exportClosure(freshGenerator)` while still including `freshLanguage` and
     *       `freshRuntime`.
     *
     * **Why it matters:** Over-exporting `design` targets, `generate-into` languages, language-model meta-languages, or
     * sibling generators pollutes per-module variants across **Gradle project** boundaries and triggers unnecessary
     * downstream cache invalidations.
     *
     * **Bugs caught:** Using `allDependencies()` in `exportClosure` or `runtimeNeeds`, following `generate-into` as a
     * runtime edge rather than only for runtimes, exporting `freshLanguage.generators()` when exporting one generator,
     * or exporting a module's own used languages instead of only their runtimes.
     */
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
        initialModules: Collection<ModuleDescriptor>,
        initialExternal: Collection<ModuleId>,
        upstream: ModuleGraph,
    ): Pair<Set<ModuleDescriptor>, Set<ModuleId>> {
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

    private fun consumerGenerationClosure(
        data: GeneratedModuleGraph,
        targetId: ModuleId,
        imports: ModelLanguageImports,
    ): ModuleClosure {
        val consumerId = ModuleId("consumer-of-${targetId.value()}")
        val consumer = syntheticSolution(consumerId)
        val combined = ModuleGraph(data.modules + consumer, data.imports + (consumerId to imports))
        return combined.generationClosure(listOf(consumer))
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
            when (val module = graph.module(id)) {
                is Language -> {
                    assertLanguageRuntimesCovered(
                        id,
                        graph,
                        externalIds,
                        assertCovered,
                        "in language expansion",
                    )
                    pending.addAll(module.extendedLanguages() + module.generators())
                }
                is Generator -> {
                    assertLanguageRuntimesCovered(
                        module.sourceLanguage(),
                        graph,
                        externalIds,
                        assertCovered,
                        "in generator expansion",
                    )
                    pending.addAll(usedAndEngagedLanguagesOf(id, data) + module.externalTemplateGenerators())
                }
                is Solution,
                is DevKit,
                null -> {}
            }
        }
    }

    private fun collectExtendedDevKits(
        startIds: Collection<ModuleId>,
        graph: ModuleGraph,
        assertCovered: (ModuleId, String) -> Unit,
    ): List<DevKit> {
        val kits = mutableListOf<DevKit>()
        val seen = mutableSetOf<ModuleId>()
        val pending = ArrayDeque(startIds)
        while (pending.isNotEmpty()) {
            val id = pending.removeFirst()
            if (!seen.add(id)) continue
            assertCovered(id, "extended devkit chain")
            (graph.module(id) as? DevKit)?.let { kit ->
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
            val actual = perturbedGraph.exportClosure(perturbed.moduleById(module.id()))
            assertEquals(expected.modules.map { it.id() }, actual.modules.map { it.id() })
            assertEquals(expected.external, actual.external)
        }
    }

    private fun assertGenerateIntoTargetLanguageDoesNotLeak(data: GeneratedModuleGraph) {
        val targetLang = data.modules.filterIsInstance<Language>().firstOrNull() ?: return
        val baseExport = data.toGraph().exportClosure(targetLang)

        val genIntoRtId = ModuleId("fresh-export-geninto-rt")
        val genIntoGenId = ModuleId("fresh-export-geninto-gen")
        val genIntoTargetId = ModuleId("fresh-export-geninto-target")
        val updatedLang =
            targetLang.withAddedDependencies(ModuleDescriptor.SCOPE_GENERATE_INTO, listOf(genIntoTargetId))
        val perturbedData =
            data.copy(
                modules =
                    data.modules.map { if (it.id() == targetLang.id()) updatedLang else it } +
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
        val actualIds = actual.modules.map { it.id() }.toSet()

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
                runtimes = listOf(metaRt.id()),
                generators = listOf(metaGen.id()),
            )
        val siblingGen =
            syntheticGenerator(ModuleId("fresh-top-lang-sibling-gen"), sourceLanguage = fixture.language.id())
        val updatedLang = fixture.language.withEdges(generators = fixture.language.generators() + siblingGen.id())
        val baseLangImports = data.modules.filterIsInstance<Language>().take(2).map { it.id() }
        val updatedImports =
            data.imports + (updatedLang.id() to modelImports(languages = baseLangImports + metaLang.id()))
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
                    ),
                updatedImports,
            )

        for (module in data.modules) {
            val expected = originalGraph.exportClosure(module)
            val actual = extendedGraph.exportClosure(module)
            assertEquals(expected.modules, actual.modules)
            assertEquals(expected.external, actual.external)
        }

        val depExportIds = extendedGraph.exportClosure(fixture.dependentSolution).modules.map { it.id() }.toSet()
        assertTrue(updatedLang.id() in depExportIds)
        assertFalse(fixture.runtime.id() in depExportIds)
        assertFalse(fixture.generator.id() in depExportIds)
        assertFalse(siblingGen.id() in depExportIds)

        val langExportIds = extendedGraph.exportClosure(updatedLang).modules.map { it.id() }.toSet()
        assertTrue(metaRt.id() in langExportIds)
        assertFalse(metaLang.id() in langExportIds)
        assertFalse(metaGen.id() in langExportIds)

        val genExportIds = extendedGraph.exportClosure(fixture.generator).modules.map { it.id() }.toSet()
        assertTrue(updatedLang.id() in genExportIds)
        assertTrue(fixture.runtime.id() in genExportIds)
        assertFalse(siblingGen.id() in genExportIds)
    }

    companion object {
        private val CLOSURE_QUERIES: List<Pair<String, (ModuleGraph, Collection<ModuleDescriptor>) -> ModuleClosure>> =
            listOf(
                "generationClosure" to { graph, roots -> graph.generationClosure(roots) },
                "runtimeClosure" to { graph, roots -> graph.runtimeClosure(roots) },
            )
    }
}
