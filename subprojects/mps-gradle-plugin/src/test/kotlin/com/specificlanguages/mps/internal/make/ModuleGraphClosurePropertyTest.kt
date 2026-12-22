package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.deps.DevKitDeps
import com.specificlanguages.mps.deps.ModelModuleDeps
import com.specificlanguages.mps.deps.ModuleId
import io.kotest.property.Arb
import io.kotest.property.arbitrary.long
import io.kotest.property.checkAll
import kotlin.random.Random
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

private const val CLOSURE_ITERATIONS = 200

/**
 * Property-based tests for the completeness and algebraic invariants of [ModuleGraph.runtimeClosure] and
 * [ModuleGraph.generationClosure].
 *
 * Properties run over randomly generated **own module** graphs with an invariant-preserving shrinker. On failure,
 * Kotest prints a seed that can be replayed via `-Dkotest.proptest.default.seed=<seed>`.
 */
class ModuleGraphClosurePropertyTest {
    @Test
    fun `runtimeClosure is closed under all runtime needs and classifies external targets`() =
        runBlocking<Unit> {
            checkAll(CLOSURE_ITERATIONS, arbGraphWithRoots()) { (data, roots) ->
                val graph = data.toGraph()
                val closure = graph.runtimeClosure(roots)
                val presentIds = (roots + closure.modules).map { it.id }.toSet()

                assertExternalIdsPure(graph, closure, "runtimeClosure")
                for (module in roots + closure.modules) {
                    assertModuleRuntimeNeedsCovered(module, data, graph, presentIds, closure.external)
                }
            }
        }

    @Test
    fun `runtimeClosure is idempotent and preserves external module IDs`() =
        runBlocking<Unit> {
            checkAll(CLOSURE_ITERATIONS, arbGraphWithRoots()) { (data, roots) ->
                val graph = data.toGraph()
                val first = graph.runtimeClosure(roots)
                val second = graph.runtimeClosure(roots + first.modules)

                assertEquals(emptyList<LoadedModule>(), second.modules)
                assertEquals(first.external, second.external)
            }
        }

    @Test
    fun `runtimeClosure is union-distributive and monotone over root sets`() =
        runBlocking<Unit> {
            checkAll(CLOSURE_ITERATIONS, arbGraphWithTwoRootSets()) { (data, firstRoots, secondRoots) ->
                val graph = data.toGraph()
                assertUnionDistributive(firstRoots, secondRoots, graph::runtimeClosure)
            }
        }

    @Test
    fun `runtimeClosure excludes roots, deduplicates, sorts by file and id, and is order-invariant`() =
        runBlocking<Unit> {
            checkAll(CLOSURE_ITERATIONS, arbGraphWithRoots(), Arb.long()) { (data, roots), seed ->
                val graph = data.toGraph()
                val closure = graph.runtimeClosure(roots)

                assertClosureShape(closure, roots)
                assertOrderInvariant(data, roots, closure, seed) { g, r -> g.runtimeClosure(r) }

                val empty = graph.runtimeClosure(emptyList())
                assertEquals(emptyList<LoadedModule>(), empty.modules)
                assertEquals(emptySet<ModuleId>(), empty.external)
            }
        }

    @Test
    fun `runtimeClosure is always a subset of generationClosure`() =
        runBlocking<Unit> {
            checkAll(CLOSURE_ITERATIONS, arbGraphWithRoots()) { (data, roots) ->
                val graph = data.toGraph()
                val runtime = graph.runtimeClosure(roots)
                val generation = graph.generationClosure(roots)

                assertTrue(
                    generation.modules.toSet().containsAll(runtime.modules),
                    "generationClosure.modules must contain all of runtimeClosure.modules",
                )
                assertTrue(
                    generation.external.containsAll(runtime.external),
                    "generationClosure.external must contain all of runtimeClosure.external",
                )
            }
        }

    @Test
    fun `generationClosure is closed under runtimeClosure and used-language generator expansion`() =
        runBlocking<Unit> {
            checkAll(CLOSURE_ITERATIONS, arbGraphWithRoots()) { (data, roots) ->
                val graph = data.toGraph()
                val generation = graph.generationClosure(roots)

                assertExternalIdsPure(graph, generation, "generationClosure")

                val runtimeOfGeneration = graph.runtimeClosure(roots + generation.modules)
                assertEquals(emptyList<LoadedModule>(), runtimeOfGeneration.modules)
                assertTrue(
                    generation.external.containsAll(runtimeOfGeneration.external),
                    "generationClosure.external must cover runtimeClosure(roots + generation.modules).external",
                )

                val presentIds = (roots + generation.modules).map { it.id }.toSet()
                for (id in activeLanguagesAndGeneratorsOf(roots, data, graph)) {
                    if (graph.module(id) != null) {
                        assertTrue(
                            id in presentIds,
                            "Active language/generator $id must be in roots or generationClosure",
                        )
                    } else {
                        assertTrue(
                            id in generation.external,
                            "External language/generator $id must be in generationClosure.external",
                        )
                    }
                }
            }
        }

    @Test
    fun `generationClosure is union-distributive, monotone, sorted, root-excluding, and order-invariant`() =
        runBlocking<Unit> {
            checkAll(CLOSURE_ITERATIONS, arbGraphWithTwoRootSets(), Arb.long()) { (data, firstRoots, secondRoots), seed
                ->
                val graph = data.toGraph()
                val combinedRoots = firstRoots + secondRoots
                val combined = assertUnionDistributive(firstRoots, secondRoots, graph::generationClosure)

                assertClosureShape(combined, combinedRoots)
                assertOrderInvariant(data, combinedRoots, combined, seed) { g, r -> g.generationClosure(r) }

                val empty = graph.generationClosure(emptyList())
                assertEquals(emptyList<LoadedModule>(), empty.modules)
                assertEquals(emptySet<ModuleId>(), empty.external)
            }
        }

    private fun assertUnionDistributive(
        firstRoots: List<LoadedModule>,
        secondRoots: List<LoadedModule>,
        closureOf: (Collection<LoadedModule>) -> ModuleClosure,
    ): ModuleClosure {
        val first = closureOf(firstRoots)
        val second = closureOf(secondRoots)
        val combinedRoots = firstRoots + secondRoots
        val combined = closureOf(combinedRoots)

        assertEquals(
            (firstRoots.toSet() + first.modules) + (secondRoots.toSet() + second.modules),
            combinedRoots.toSet() + combined.modules,
        )
        assertEquals(first.external + second.external, combined.external)
        return combined
    }

    private fun assertOrderInvariant(
        data: GeneratedModuleGraph,
        roots: List<LoadedModule>,
        expected: ModuleClosure,
        seed: Long,
        closureOf: (ModuleGraph, Collection<LoadedModule>) -> ModuleClosure,
    ) {
        val rng = Random(seed)
        val shuffledGraph = data.toGraph(data.modules.shuffled(rng))
        val permuted = closureOf(shuffledGraph, (roots + roots).shuffled(rng))
        assertEquals(expected.modules, permuted.modules)
        assertEquals(expected.external, permuted.external)
        assertEquals(expected.files, permuted.files)
    }

    private fun assertClosureShape(closure: ModuleClosure, roots: Collection<LoadedModule>) {
        val rootSet = roots.toSet()
        assertTrue(closure.modules.none { it in rootSet }, "Closure must never contain any root module")
        assertClosureSortedAndUnique(closure, "Closure")
    }

    private fun assertModuleRuntimeNeedsCovered(
        module: LoadedModule,
        data: GeneratedModuleGraph,
        graph: ModuleGraph,
        presentIds: Set<ModuleId>,
        externalIds: Set<ModuleId>,
    ) {
        fun assertCovered(target: ModuleId, reason: String) {
            val covered = if (graph.module(target) != null) target in presentIds else target in externalIds
            assertTrue(covered, "Expected $target ($reason) to be in roots/closure.modules or closure.external")
        }

        val directRuntimeTargets = buildList {
            addAll(directNeedsOf(module, graph))
            when (val deps = module.deps) {
                is ModelModuleDeps -> addAll(runtimeDependenciesOf(deps))
                is DevKitDeps -> {}
            }
        }
        for (target in directRuntimeTargets) {
            assertCovered(target, "direct runtime need of ${module.id}")
        }
        for (langId in usedAndEngagedLanguagesOf(module, data)) {
            assertLanguageRuntimesCovered(
                langId,
                graph,
                externalIds,
                ::assertCovered,
                "used/engaged by ${module.id}",
            )
        }
    }
}
