package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.deps.DevKitDeps
import com.specificlanguages.mps.deps.GeneratorDeps
import com.specificlanguages.mps.deps.LanguageDeps
import com.specificlanguages.mps.deps.ModelModuleDeps
import com.specificlanguages.mps.deps.ModuleId
import com.specificlanguages.mps.deps.SolutionDeps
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
 * Property-based tests for [ModuleGraph.makeOrder] / [MakeOrder] queries (`stronglyConnectedComponents`,
 * `reachableFrom`), cross-query scheduling invariants with [ModuleGraph.generationClosure], and shared
 * language/generator descriptor lookup.
 *
 * On failure, Kotest prints a seed that can be replayed via `-Dkotest.proptest.default.seed=<seed>`.
 */
class ModuleGraphOrderPropertyTest {
    @Test
    fun `stronglyConnectedComponents is a dependencies-first topological partition of all own modules`() =
        runBlocking<Unit> {
            checkAll(ORDER_ITERATIONS, arbModuleGraph(), Arb.long()) { data, seed ->
                val makeOrder = data.toGraph().makeOrder()
                val components = makeOrder.stronglyConnectedComponents()
                val ownIds = data.modules.map { it.id }.toSet()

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

                val shuffled = data.toGraph(data.modules.shuffled(Random(seed))).makeOrder()
                assertEquals(
                    components.map { it.toSet() }.toSet(),
                    shuffled.stronglyConnectedComponents().map { it.toSet() }.toSet(),
                )
            }
        }

    @Test
    fun `reachableFrom is own-only, start-excluding, idempotent, union-distributive, and order-invariant`() =
        runBlocking<Unit> {
            checkAll(ORDER_ITERATIONS, arbGraphWithTwoRootSets(), Arb.long()) { (data, firstRoots, secondRoots), seed ->
                val makeOrder = data.toGraph().makeOrder()
                val ownIds = data.modules.map { it.id }.toSet()
                val firstIds = firstRoots.map { it.id }.toSet()
                val secondIds = secondRoots.map { it.id }.toSet()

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
                val shuffledOrder = data.toGraph(data.modules.shuffled(rng)).makeOrder()
                assertEquals(rCombined, shuffledOrder.reachableFrom(combinedIds.toList().shuffled(rng)))
            }
        }

    @Test
    fun `reachableFrom includes all make-order edges and excludes a language's own isolated runtimes and generators`() =
        runBlocking<Unit> {
            checkAll(ORDER_ITERATIONS, arbModuleGraph()) { data ->
                val graph = data.toGraph()
                val makeOrder = graph.makeOrder()
                val ownIds = data.modules.map { it.id }.toSet()

                for (module in data.modules) {
                    assertMakeOrderEdgesCovered(module, data, graph, makeOrder, ownIds)
                }

                assertFreshLanguageNotOrderedAfterOwnRuntimeOrGenerator(data)
            }
        }

    @Test
    fun `generationClosure own modules are always reachable in make order and belong to earlier SCCs`() =
        runBlocking<Unit> {
            checkAll(ORDER_ITERATIONS, arbGraphWithRoots()) { (data, roots) ->
                val graph = data.toGraph()
                val makeOrder = graph.makeOrder()
                val generationIds = graph.generationClosure(roots).modules.map { it.id }.toSet()
                val reachableIds = makeOrder.reachableFrom(roots.map { it.id })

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
                        val neededIndex = componentIndex.getValue(needed.id)
                        assertTrue(
                            neededIndex < index,
                            "Module ${needed.id} (SCC $neededIndex) needed to generate SCC $index must be made earlier",
                        )
                    }
                }
            }
        }

    @Test
    fun `module and modulesOf respect shared language and generator descriptor files regardless of input order`() =
        runBlocking<Unit> {
            checkAll(ORDER_ITERATIONS, arbModuleGraph()) { data ->
                val generatorsFirstWithDuplicates =
                    (data.modules + data.modules).sortedByDescending { it.deps is GeneratorDeps }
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
                    assertEquals(module, graph.module(module.id))
                    val expected: Set<LoadedModule> =
                        when (val deps = module.deps) {
                            is GeneratorDeps -> continue
                            is LanguageDeps -> setOf(module) + deps.generators().map { data.moduleById(it) }
                            is SolutionDeps,
                            is DevKitDeps -> setOf(module)
                        }
                    val file = module.file.toFile()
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
        module: LoadedModule,
        data: GeneratedModuleGraph,
        graph: ModuleGraph,
        makeOrder: MakeOrder,
        ownIds: Set<ModuleId>,
    ) {
        val reachedOrSelf = makeOrder.reachableFrom(listOf(module.id)) + module.id
        val expectedDirect = buildList {
            addAll(directNeedsOf(module, graph))
            addAll(generationPlanGeneratorsOf(module, data))
            when (val deps = module.deps) {
                is ModelModuleDeps -> addAll(deps.allDependencies())
                is DevKitDeps -> {}
            }
            for (usedLang in usedAndEngagedLanguagesOf(module, data)) {
                for (extLang in extendedLanguageChainOf(usedLang, graph)) {
                    add(extLang)
                    (graph.module(extLang)?.deps as? LanguageDeps)?.let { addAll(it.generators()) }
                }
                for (rtLang in languageRuntimeChainOf(usedLang, graph)) {
                    (graph.module(rtLang)?.deps as? LanguageDeps)?.let { addAll(it.runtimes()) }
                }
            }
        }
        for (target in expectedDirect) {
            if (target in ownIds) {
                assertTrue(
                    target in reachedOrSelf,
                    "Expected own make-order target $target reachable from ${module.id}",
                )
            }
        }
    }

    private fun assertFreshLanguageNotOrderedAfterOwnRuntimeOrGenerator(data: GeneratedModuleGraph) {
        val fixture = withFreshLanguageFixture(data)
        val reachable = fixture.graph.makeOrder().reachableFrom(listOf(fixture.language.id))
        assertFalse(
            fixture.generator.id in reachable,
            "Language ${fixture.language.id} must not be made after its own generator",
        )
        assertFalse(
            fixture.runtime.id in reachable,
            "Language ${fixture.language.id} must not be made after its own runtime",
        )
    }
}
