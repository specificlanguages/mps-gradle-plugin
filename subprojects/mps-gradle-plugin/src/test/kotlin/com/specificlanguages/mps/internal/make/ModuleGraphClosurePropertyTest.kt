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
    /**
     * **Property:** `runtimeClosure(roots)` is closed under every runtime-needed relation, and every referenced
     * **module ID** that is not an **own module** is recorded in `closure.external` (while no own module ID ever
     * appears in `closure.external`).
     *
     * Specifically, for every module `m` in `roots ∪ closure.modules`:
     * - if `m` is a [ModelModule], all runtime-scoped declared dependencies of `m` (every scope other than `design` and
     *   `generate-into`, including `default`, `extends`, and unknown custom scopes — even when the same target also
     *   appears under `design` or `generate-into`),
     * - if `m` is a [Language], all languages that `m` extends,
     * - if `m` is a [Generator], its source language, the runtimes of its source language, and its `external-templates`
     *   generators,
     * - if `m` is a [DevKit], its exported solutions and extended devkits,
     * - all devkits imported by `m`'s models, and
     * - all runtimes of languages that `m` uses (directly or via transitively extended own devkits) or engages on
     *   generation, walked through `extendedLanguages` and `generate-into` chains land in `roots ∪ closure.modules` (if
     *   own) or `closure.external` (if external).
     *
     * **Why it matters:** `buildSolutions` variant exports rely directly on `runtimeClosure`, and `generationClosure`
     * computes it internally for the **make worker** so MPS can load every class and resolve references. Any missing
     * runtime dependency causes class-loading or unresolved-reference failures in downstream **Gradle projects** or
     * **make tasks**.
     *
     * **Bugs caught:** Omitting any runtime edge kind (such as `extends` or unknown dependency scopes,
     * `exportedSolutions`, `extendedDevKits`, model devkits, a generator's source-language runtimes,
     * `externalTemplateGenerators`, or runtimes of `generate-into` / extended / engaged languages), subtracting
     * non-runtime target IDs instead of filtering by scope (dropping targets that appear under both a runtime scope and
     * `design` / `generate-into`), stopping traversal before reaching a fixed point, or failing to classify missing
     * targets as external.
     */
    @Test
    fun `runtimeClosure is closed under all runtime needs and classifies external targets`() =
        runBlocking<Unit> {
            checkAll(CLOSURE_ITERATIONS, arbGraphWithRoots()) { (data, roots) ->
                val graph = data.toGraph()
                val closure = graph.runtimeClosure(roots)
                val presentIds = (roots + closure.modules).map { it.id() }.toSet()

                assertExternalIdsPure(graph, closure, "runtimeClosure")
                for (module in roots + closure.modules) {
                    assertModuleRuntimeNeedsCovered(module, data, graph, presentIds, closure.external)
                }
            }
        }

    /**
     * **Property:** `runtimeClosure` is idempotent: running `runtimeClosure(roots + closure.modules)` discovers no new
     * **own modules** and reports the exact same set of **external module** IDs.
     *
     * **Why it matters:** A runtime closure represents a self-contained loadable set of modules for a `buildSolutions`
     * export or **make worker**. If re-closing the result discovered further modules, loading the closure would leave
     * transitive runtime dependencies missing.
     *
     * **Bugs caught:** One-hop or bounded-depth traversal, forgetting to enqueue newly discovered runtimes or devkit
     * exports for further expansion, or treating root modules differently from transitively reached modules.
     */
    @Test
    fun `runtimeClosure is idempotent and preserves external module IDs`() =
        runBlocking<Unit> {
            checkAll(CLOSURE_ITERATIONS, arbGraphWithRoots()) { (data, roots) ->
                val graph = data.toGraph()
                val first = graph.runtimeClosure(roots)
                val second = graph.runtimeClosure(roots + first.modules)

                assertEquals(emptyList<ModuleDescriptor>(), second.modules)
                assertEquals(first.external, second.external)
            }
        }

    /**
     * **Property:** `runtimeClosure` is union-distributive (additive) and therefore monotone over root sets: `(A ∪ B) ∪
     * runtimeClosure(A ∪ B).modules == (A ∪ runtimeClosure(A).modules) ∪ (B ∪ runtimeClosure(B).modules)` and
     * `runtimeClosure(A ∪ B).external == runtimeClosure(A).external ∪ runtimeClosure(B).external`.
     *
     * **Why it matters:** Callers pass multiple roots together (e.g., all published **build solutions** or all modules
     * in a **module cycle**). Adding another root must never drop a module or **external module** ID needed by an
     * existing root, and computing the combined closure must equal the union of individual closures.
     *
     * **Bugs caught:** Premature `seen` pruning that interferes across roots, stateful leakage between traversal
     * branches, or incorrect root exclusion hiding modules needed by another root.
     */
    @Test
    fun `runtimeClosure is union-distributive and monotone over root sets`() =
        runBlocking<Unit> {
            checkAll(CLOSURE_ITERATIONS, arbGraphWithTwoRootSets()) { (data, firstRoots, secondRoots) ->
                val graph = data.toGraph()
                assertUnionDistributive(firstRoots, secondRoots, graph::runtimeClosure)
            }
        }

    /**
     * **Property:** `runtimeClosure` never includes any root in `closure.modules`, contains no duplicate descriptors,
     * sorts `closure.modules` deterministically by `(file, id)`, deduplicates `closure.files` (when a language and its
     * generators share a `.mpl` file), and yields identical results regardless of root order, duplicate roots, or the
     * order of modules passed to [ModuleGraph].
     *
     * **Why it matters:** Gradle build-cache keys and **make task** input lists depend on deterministic file ordering;
     * leaving a root inside `closure.modules` would wire a **make task** to treat its own targets as dependency inputs.
     *
     * **Bugs caught:** Failing to exclude roots reached back through cycles, duplicate descriptors along diamond paths,
     * missing tie-breaking by **module ID** for shared `.mpl` files, or hash-order non-determinism.
     */
    @Test
    fun `runtimeClosure excludes roots, deduplicates, sorts by file and id, and is order-invariant`() =
        runBlocking<Unit> {
            checkAll(CLOSURE_ITERATIONS, arbGraphWithRoots(), Arb.long()) { (data, roots), seed ->
                val graph = data.toGraph()
                val closure = graph.runtimeClosure(roots)

                assertClosureShape(closure, roots)
                assertOrderInvariant(data, roots, closure, seed) { g, r -> g.runtimeClosure(r) }

                val empty = graph.runtimeClosure(emptyList())
                assertEquals(emptyList<ModuleDescriptor>(), empty.modules)
                assertEquals(emptySet<ModuleId>(), empty.external)
            }
        }

    /**
     * **Property:** For any root set, `runtimeClosure(roots)` is a subset of `generationClosure(roots)`, for both **own
     * modules** and **external module** IDs.
     *
     * **Why it matters:** Generating roots in a **make task** resolves model references into the roots' dependencies
     * and compiles the generated code against those dependencies and the runtimes of used/engaged languages. Every
     * module required to load `roots` at runtime must therefore also be loaded when generating `roots`.
     *
     * **Bugs caught:** Failing to include `roots` alongside `languagesAndGenerators` as starting points of the final
     * runtime closure in `generationClosure`, or dropping `closure.external` when merging external IDs.
     */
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

    /**
     * **Property:** `generationClosure(roots)` is:
     * 1. **Closed under `runtimeClosure`**: `runtimeClosure(roots + generation.modules).modules` is empty and its
     *    external IDs equal `generation.external`. *(Note: `generationClosure` is intentionally NOT idempotent under
     *    itself; see [ModuleGraphNonLeakagePropertyTest] for the direct proof that a runtime dependency's used
     *    languages stay out of `generationClosure`.)*
     * 2. **Closed under used/engaged language and generator expansion**: every language used or engaged by any root
     *    (including via transitively extended own devkits), every language it extends, every generator of those
     *    languages, and recursively every `external-templates` generator and every language those generators use or
     *    engage is present in `roots ∪ generation.modules` (if own) or `generation.external` (if external).
     * 3. **Pure in `external`**: no **own module** ID ever appears in `generation.external`.
     *
     * **Why it matters:** The **make worker** loads `roots` and `generationClosure(roots)` into its synthetic **MPS
     * project** to run generators and compile outputs. Every invoked generator and every module loaded alongside it
     * must have its complete runtime classpath present, and every target language / external template generator must be
     * loaded so multi-step generation succeeds.
     *
     * **Bugs caught:** Returning used languages and generators without computing their runtime closure, missing
     * `engagedLanguages`, missing devkit-exported languages, failing to follow `extendedLanguages` of used languages,
     * or failing to recurse from a generator to its target languages and `external-templates` generators.
     */
    @Test
    fun `generationClosure is closed under runtimeClosure and used-language generator expansion`() =
        runBlocking<Unit> {
            checkAll(CLOSURE_ITERATIONS, arbGraphWithRoots()) { (data, roots) ->
                val graph = data.toGraph()
                val generation = graph.generationClosure(roots)

                assertExternalIdsPure(graph, generation, "generationClosure")

                val runtimeOfGeneration = graph.runtimeClosure(roots + generation.modules)
                assertEquals(emptyList<ModuleDescriptor>(), runtimeOfGeneration.modules)
                assertEquals(runtimeOfGeneration.external, generation.external)

                val presentIds = (roots + generation.modules).map { it.id() }.toSet()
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

    /**
     * **Property:** `generationClosure` is union-distributive and monotone over root sets, never contains any root in
     * `closure.modules`, deduplicates descriptors and `files`, sorts by `(file, id)`, and is invariant to root
     * ordering, duplicate roots, and the module order passed to [ModuleGraph].
     *
     * **Why it matters:** A **module cycle** **make task** calls `generationClosure(targets)` on all modules in the
     * cycle at once. The loaded modules must be the exact union of what each target needs, in a deterministic order for
     * Gradle build-cache key stability, with no target listed as a dependency of itself.
     *
     * **Bugs caught:** Shared `seen`-set interference between roots, leaking roots back through cyclic language or
     * generator references, duplicate descriptors/files, or input-order-dependent output.
     */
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
                assertEquals(emptyList<ModuleDescriptor>(), empty.modules)
                assertEquals(emptySet<ModuleId>(), empty.external)
            }
        }

    private fun assertExternalIdsPure(graph: ModuleGraph, closure: ModuleClosure, label: String) {
        for (externalId in closure.external) {
            assertTrue(
                graph.module(externalId) == null,
                "Own module $externalId must not appear in $label.external",
            )
        }
    }

    private fun assertUnionDistributive(
        firstRoots: List<ModuleDescriptor>,
        secondRoots: List<ModuleDescriptor>,
        closureOf: (Collection<ModuleDescriptor>) -> ModuleClosure,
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
        roots: List<ModuleDescriptor>,
        expected: ModuleClosure,
        seed: Long,
        closureOf: (ModuleGraph, Collection<ModuleDescriptor>) -> ModuleClosure,
    ) {
        val rng = Random(seed)
        val shuffledGraph = data.toGraph(data.modules.shuffled(rng))
        val permuted = closureOf(shuffledGraph, (roots + roots).shuffled(rng))
        assertEquals(expected.modules, permuted.modules)
        assertEquals(expected.external, permuted.external)
        assertEquals(expected.files, permuted.files)
    }

    private fun assertClosureShape(closure: ModuleClosure, roots: Collection<ModuleDescriptor>) {
        val rootSet = roots.toSet()
        assertTrue(closure.modules.none { it in rootSet }, "Closure must never contain any root module")
        assertEquals(closure.modules.toSet().size, closure.modules.size, "Closure must not contain duplicate modules")
        assertEquals(
            closure.modules.sortedWith(compareBy({ it.file() }, { it.id() })),
            closure.modules,
            "Closure modules must be sorted by (file, id)",
        )
        assertEquals(
            closure.modules.map { it.file().toFile() }.distinct(),
            closure.files,
            "Closure files must match distinct descriptor files of closure.modules",
        )
    }

    private fun assertModuleRuntimeNeedsCovered(
        module: ModuleDescriptor,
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
            addAll(directNeedsOf(module, data, graph))
            when (module) {
                is ModelModule -> addAll(runtimeDependenciesOf(module))
                is DevKit -> {}
            }
        }
        for (target in directRuntimeTargets) {
            assertCovered(target, "direct runtime need of ${module.id()}")
        }
        for (langId in usedAndEngagedLanguagesOf(module.id(), data)) {
            assertLanguageRuntimesCovered(langId, module.id(), graph, ::assertCovered, externalIds)
        }
    }

    private fun assertLanguageRuntimesCovered(
        langId: ModuleId,
        ownerId: ModuleId,
        graph: ModuleGraph,
        assertCovered: (ModuleId, String) -> Unit,
        externalIds: Set<ModuleId>,
    ) {
        for (chainId in languageRuntimeChainOf(langId, graph)) {
            when (val lang = graph.module(chainId)) {
                null ->
                    assertTrue(
                        chainId in externalIds,
                        "External language $chainId used/engaged by $ownerId must be in external",
                    )
                is Language ->
                    for (rt in lang.runtimes()) {
                        assertCovered(rt, "runtime of language $chainId used/engaged by $ownerId")
                    }
                is Generator,
                is Solution,
                is DevKit -> {}
            }
        }
    }
}
