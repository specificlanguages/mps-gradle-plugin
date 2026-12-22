package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.modelparser.DevKit
import com.specificlanguages.mps.modelparser.Generator
import com.specificlanguages.mps.modelparser.Language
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
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

private const val ORDER_ITERATIONS = 200

/**
 * Property-based tests for [MakeOrder]'s make-order queries (`stronglyConnectedComponents`, `reachableFrom`),
 * cross-query scheduling invariants with [ModuleGraph.generationClosure], and shared language/generator descriptor
 * lookup.
 *
 * On failure, Kotest prints a seed that can be replayed via `-Dkotest.proptest.default.seed=<seed>`.
 */
class ModuleGraphOrderPropertyTest {
    /**
     * **Property:** `stronglyConnectedComponents()` produces a valid, dependencies-first topological partition of all
     * **own modules** in the graph:
     * 1. Components are non-empty, pairwise disjoint, and their union equals all own **module IDs**.
     * 2. Dependencies come first: whenever `v ∈ reachableFrom(listOf(u))`, `componentIndex[v] <= componentIndex[u]`.
     * 3. Exact strong connectivity: distinct modules `u` and `v` belong to the same component **if and only if** they
     *    are mutually reachable (`v ∈ reachableFrom(listOf(u))` and `u ∈ reachableFrom(listOf(v))`).
     * 4. The set of components (as sets of module IDs) is invariant to the order of modules passed to [ModuleGraph].
     *
     * **Why it matters:** `MakeTaskPlan` iterates over `stronglyConnectedComponents()` in order to schedule one **make
     * task** per **module cycle** and wire Gradle task dependencies to earlier tasks. Any missing/duplicated module,
     * wrong order, or unmerged cycle causes missing tasks, broken task wiring, or Gradle circular-dependency errors.
     *
     * **Bugs caught:** Tarjan's algorithm errors (wrong `lowLink` update, missing `onStack` guard, popping past the
     * component root, dropping isolated nodes, or emitting components in topological instead of reverse-topological
     * order).
     */
    @Test
    fun `stronglyConnectedComponents is a dependencies-first topological partition of all own modules`() =
        runBlocking<Unit> {
            checkAll(ORDER_ITERATIONS, arbModuleGraph(), Arb.long()) { data, seed ->
                val makeOrder = MakeOrder(data.toGraph())
                val components = makeOrder.stronglyConnectedComponents()
                val ownIds = data.modules.map { it.id() }.toSet()

                assertTrue(components.all { it.isNotEmpty() }, "Every SCC must be non-empty")
                val flat = components.flatten()
                assertEquals(ownIds.size, flat.size, "SCCs must not duplicate or omit any own module")
                assertEquals(ownIds, flat.toSet(), "Union of SCCs must equal all own modules")

                val componentIndex = componentIndexMap(components)
                val reachableByNode = ownIds.associateWith { id -> makeOrder.reachableFrom(listOf(id)) }

                for (u in ownIds) {
                    val uIndex = componentIndex.getValue(u)
                    val uReachable = reachableByNode.getValue(u)
                    for (v in uReachable) {
                        assertTrue(
                            componentIndex.getValue(v) <= uIndex,
                            "Dependency $v (SCC ${componentIndex[v]}) must precede $u (SCC $uIndex)",
                        )
                    }
                    for (v in ownIds) {
                        if (u == v) continue
                        val sameScc = uIndex == componentIndex.getValue(v)
                        val mutuallyReachable = v in uReachable && u in reachableByNode.getValue(v)
                        assertEquals(
                            mutuallyReachable,
                            sameScc,
                            "Modules $u and $v share an SCC iff they are mutually reachable",
                        )
                    }
                }

                val shuffled = MakeOrder(data.toGraph(data.modules.shuffled(Random(seed))))
                assertEquals(
                    components.map { it.toSet() }.toSet(),
                    shuffled.stronglyConnectedComponents().map { it.toSet() }.toSet(),
                )
            }
        }

    /**
     * **Property:** `reachableFrom` satisfies the algebraic laws of graph reachability on **own modules**:
     * 1. Returns only **own module** IDs (never **external module** IDs).
     * 2. Excludes all IDs in `start`.
     * 3. Is idempotent: `reachableFrom(start + reachableFrom(start))` is empty.
     * 4. Is union-distributive (and therefore monotone) over start sets: `(A ∪ B) ∪ reachableFrom(A ∪ B) == (A ∪
     *    reachableFrom(A)) ∪ (B ∪ reachableFrom(B))`.
     * 5. Is invariant to the order of modules passed to [ModuleGraph] and to the order of `start`.
     *
     * **Why it matters:** `MakeTaskPlan` calls `reachableFrom(targets)` to collect every **own module** made before a
     * **module cycle** and looks each ID up with `graph.module(id)!!`. External IDs would crash planning; including a
     * target would wire a self-dependency; non-transitivity would miss upstream **make task** dependencies.
     *
     * **Bugs caught:** Leaking external IDs into make-order edges, failing to exclude `start` on cycles, stopping
     * traversal before fixed point, or order-dependent pruning across multiple start IDs.
     */
    @Test
    fun `reachableFrom is own-only, start-excluding, idempotent, union-distributive, and order-invariant`() =
        runBlocking<Unit> {
            checkAll(ORDER_ITERATIONS, arbGraphWithTwoRootSets(), Arb.long()) { (data, firstRoots, secondRoots), seed ->
                val makeOrder = MakeOrder(data.toGraph())
                val ownIds = data.modules.map { it.id() }.toSet()
                val firstIds = firstRoots.map { it.id() }.toSet()
                val secondIds = secondRoots.map { it.id() }.toSet()

                val rFirst = makeOrder.reachableFrom(firstIds)
                val rSecond = makeOrder.reachableFrom(secondIds)
                val combinedIds = firstIds + secondIds
                val rCombined = makeOrder.reachableFrom(combinedIds)

                assertTrue(rCombined.all { it in ownIds }, "reachableFrom must return only own module IDs")
                assertTrue(rCombined.none { it in combinedIds }, "reachableFrom must exclude start modules")
                assertEquals(emptySet<ModuleId>(), makeOrder.reachableFrom(emptyList()))
                assertEquals(emptySet<ModuleId>(), makeOrder.reachableFrom(combinedIds + rCombined))
                assertEquals((firstIds + rFirst) + (secondIds + rSecond), combinedIds + rCombined)

                val rng = Random(seed)
                val shuffledOrder = MakeOrder(data.toGraph(data.modules.shuffled(rng)))
                assertEquals(rCombined, shuffledOrder.reachableFrom(combinedIds.toList().shuffled(rng)))
            }
        }

    /**
     * **Property:** `reachableFrom` respects MPS's make-order edges (`ModulesCluster.fillEdges`):
     * 1. Every own target along dependencies of **all** scopes (`default`, `design`, `generate-into`, `extends`, and
     *    unknown custom scopes), `extendedLanguages`, `externalTemplateGenerators`, `exportedSolutions`,
     *    `extendedDevKits`, model devkits, a generator's source language and its runtimes, and used/engaged languages
     *    with their extended languages, generators, and runtimes (through extended and `generate-into` chains) is
     *    reachable.
     * 2. A language is *not* ordered after its own isolated runtimes or its own isolated generators unless another path
     *    (such as self-use) reaches them.
     *
     * **Why it matters:** Unlike `runtimeClosure`, MPS's make order includes `design` and `generate-into` dependencies,
     * while leaving a language unordered with respect to its own runtimes and generators so runtime solutions written
     * in their own language (when the language has no generators) and generators themselves can be made in separate
     * **make tasks** without forming artificial **module cycles**.
     *
     * **Bugs caught:** Filtering out `design`/`generate-into` dependencies in `makeOrderEdgesOf`, forgetting engaged
     * languages or devkit exports, or accidentally adding edges from a language to its own runtimes or generators.
     */
    @Test
    fun `reachableFrom includes all make-order edges and excludes a language's own isolated runtimes and generators`() =
        runBlocking<Unit> {
            checkAll(ORDER_ITERATIONS, arbModuleGraph()) { data ->
                val graph = data.toGraph()
                val makeOrder = MakeOrder(graph)
                val ownIds = data.modules.map { it.id() }.toSet()

                for (module in data.modules) {
                    assertMakeOrderEdgesCovered(module, data, graph, makeOrder, ownIds)
                }

                assertFreshLanguageNotOrderedAfterOwnRuntimeOrGenerator(data)
            }
        }

    /**
     * **Property:** Every **own module** in `generationClosure(roots)` is also in `reachableFrom(roots)`, and for every
     * **module cycle** (SCC) `C` returned by `stronglyConnectedComponents()`, every module in `generationClosure(C)`
     * belongs to an SCC strictly *before* `C`.
     *
     * **Why it matters:** `MakeTaskPlan` relies directly on this cross-query theorem (asserting every made module in
     * `generationClosure(targets)` already has a planned **make task** from an earlier SCC). If `generationClosure`
     * ever required an own module not reachable in the make order, planning would fail with `"is made after the modules
     * that need it"`, or a **make task** would load unbuilt outputs from a later task.
     *
     * **Bugs caught:** Drift between `generationClosure` / `runtimeNeeds` and `makeOrderEdgesOf` — for example,
     * following a new dependency kind (like engaged languages, model devkits, external template generators, or
     * `generate-into` runtimes) in closures while forgetting to add the corresponding edge to `makeOrderEdgesOf`.
     */
    @Test
    fun `generationClosure own modules are always reachable in make order and belong to earlier SCCs`() =
        runBlocking<Unit> {
            checkAll(ORDER_ITERATIONS, arbGraphWithRoots()) { (data, roots) ->
                val graph = data.toGraph()
                val makeOrder = MakeOrder(graph)
                val generationIds = graph.generationClosure(roots).modules.map { it.id() }.toSet()
                val reachableIds = makeOrder.reachableFrom(roots.map { it.id() })

                assertTrue(
                    reachableIds.containsAll(generationIds),
                    "Every own module in generationClosure (${generationIds - reachableIds}) must be reachable in make order",
                )

                val components = makeOrder.stronglyConnectedComponents()
                val componentIndex = componentIndexMap(components)
                for ((index, component) in components.withIndex()) {
                    val componentModules = component.map { graph.module(it)!! }
                    val closure = graph.generationClosure(componentModules)
                    for (needed in closure.modules) {
                        val neededIndex = componentIndex.getValue(needed.id())
                        assertTrue(
                            neededIndex < index,
                            "Module ${needed.id()} (SCC $neededIndex) needed to generate SCC $index must be made earlier",
                        )
                    }
                }
            }
        }

    /**
     * **Property:** Lookup methods `module(file)`, `module(id)`, and `modulesOf(files)` honor the shared-descriptor
     * layout of MPS languages and their nested generators regardless of module input order or duplicate descriptors:
     * - [ModuleGraph.modules] deduplicates duplicate descriptors passed to the constructor.
     * - `module(file)` always returns the language (or solution/devkit), never a generator, even when generators
     *   precede their language in the constructor input, and returns `null` for unknown files.
     * - `module(id)` resolves every own module including generators, and returns `null` for **external module** IDs.
     * - `modulesOf(files)` returns a language together with all of its nested generators (or the single solution /
     *   devkit), deduplicating repeated files and ignoring files not in the graph.
     *
     * **Why it matters:** A language and its generators share one `.mpl` file, and `MakeTaskPlan` uses `module(file)`
     * to match each **listed module** to its language descriptor while `modulesOf` expands descriptor files into all
     * modules they define.
     *
     * **Bugs caught:** Returning a generator instead of its source language from `module(file)` when input order puts
     * generators first, dropping nested generators in `modulesOf`, failing to deduplicate constructor modules or
     * repeated file arguments, or mishandling unknown IDs/files.
     */
    @Test
    fun `module and modulesOf respect shared language and generator descriptor files regardless of input order`() =
        runBlocking<Unit> {
            checkAll(ORDER_ITERATIONS, arbModuleGraph()) { data ->
                val generatorsFirstWithDuplicates = (data.modules + data.modules).sortedByDescending { it is Generator }
                val graph = data.toGraph(generatorsFirstWithDuplicates)
                val missingFile = syntheticLanguageFile(ModuleId("nonexistent-missing")).toFile()

                assertEquals(
                    data.modules.size,
                    graph.modules.size,
                    "Constructor must deduplicate duplicate descriptors",
                )
                assertNull(graph.module(missingFile))
                for (externalId in data.externalIds.all) {
                    assertNull(graph.module(externalId), "External ID $externalId must not resolve via module(id)")
                }

                for (module in data.modules) {
                    assertEquals(module, graph.module(module.id()))
                    val expected: Set<ModuleDescriptor> =
                        when (module) {
                            is Generator -> continue
                            is Language -> setOf(module) + module.generators().map { data.moduleById(it) }
                            is Solution,
                            is DevKit -> setOf(module)
                        }
                    val file = module.file().toFile()
                    assertEquals(module, graph.module(file))
                    val resolved = graph.modulesOf(listOf(file, file, missingFile))
                    assertEquals(expected.size, resolved.size, "modulesOf must deduplicate repeated files")
                    assertEquals(expected, resolved.toSet())
                }
            }
        }

    private fun componentIndexMap(components: List<List<ModuleId>>): Map<ModuleId, Int> = buildMap {
        components.forEachIndexed { idx, component -> component.forEach { id -> put(id, idx) } }
    }

    private fun assertMakeOrderEdgesCovered(
        module: ModuleDescriptor,
        data: GeneratedModuleGraph,
        graph: ModuleGraph,
        makeOrder: MakeOrder,
        ownIds: Set<ModuleId>,
    ) {
        val reachedOrSelf = makeOrder.reachableFrom(listOf(module.id())) + module.id()
        val expectedDirect = buildList {
            addAll(directNeedsOf(module, data, graph))
            when (module) {
                is ModelModule -> addAll(module.allDependencies())
                is DevKit -> {}
            }
            for (usedLang in usedAndEngagedLanguagesOf(module.id(), data)) {
                for (extLang in extendedLanguageChainOf(usedLang, graph)) {
                    add(extLang)
                    (graph.module(extLang) as? Language)?.let { addAll(it.generators()) }
                }
                for (rtLang in languageRuntimeChainOf(usedLang, graph)) {
                    (graph.module(rtLang) as? Language)?.let { addAll(it.runtimes()) }
                }
            }
        }
        for (target in expectedDirect) {
            if (target in ownIds) {
                assertTrue(
                    target in reachedOrSelf,
                    "Expected own make-order target $target reachable from ${module.id()}",
                )
            }
        }
    }

    private fun assertFreshLanguageNotOrderedAfterOwnRuntimeOrGenerator(data: GeneratedModuleGraph) {
        val fixture = withFreshLanguageFixture(data)
        val reachable = MakeOrder(fixture.graph).reachableFrom(listOf(fixture.language.id()))
        assertFalse(
            fixture.generator.id() in reachable,
            "Language ${fixture.language.id()} must not be made after its own generator",
        )
        assertFalse(
            fixture.runtime.id() in reachable,
            "Language ${fixture.language.id()} must not be made after its own runtime",
        )
    }
}
