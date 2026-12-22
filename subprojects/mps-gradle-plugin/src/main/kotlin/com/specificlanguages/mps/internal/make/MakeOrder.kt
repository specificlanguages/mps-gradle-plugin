package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.deps.DevKitDeps
import com.specificlanguages.mps.deps.LanguageDeps
import com.specificlanguages.mps.deps.ModelModuleDeps
import com.specificlanguages.mps.deps.ModuleId

/**
 * The make-order scheduling graph of the **own modules** in [graph], as MPS orders the modules that it makes
 * (`ModulesCluster.fillEdges`), plus devkit generation plan dependencies:
 * - the languages a module extends;
 * - the languages it uses, engages on generation, or requires via generation plans of directly imported own devkits,
 *   with the languages that these extend, and their generators;
 * - the generators directly required by generation plans of directly imported own devkits;
 * - its dependencies of every scope, the generators whose templates it uses, the devkits that its models use, and the
 *   plan-owning modules of generation plans on directly imported own devkits;
 * - for a generator, its language and the runtimes of its language, which MPS counts as dependencies of a generator;
 * - the runtimes of the languages it uses, engages, or requires via generation plans, including those of the languages
 *   they extend and generate into;
 * - for a devkit, the solutions it exports and the devkits it extends.
 */
internal class MakeOrder(graph: ModuleGraph) {
    private val moduleIds: List<ModuleId> = graph.modules.map { it.id }
    private val edges: Map<ModuleId, Set<ModuleId>> =
        graph.modules.associate { module -> module.id to makeOrderEdgesOf(module, graph) }

    /** Modules reachable from [start] (IDs of modules) along the edges of the make order, without [start] itself. */
    fun reachableFrom(start: Collection<ModuleId>): Set<ModuleId> {
        val reachable = linkedSetOf<ModuleId>()
        val pending = ArrayDeque(start.flatMap(edges::getValue))
        while (pending.isNotEmpty()) {
            val next = pending.removeFirst()
            if (next in start || !reachable.add(next)) continue
            pending.addAll(edges.getValue(next))
        }
        return reachable
    }

    /** Strongly connected components along the edges of the make order (IDs of modules), dependencies first. */
    fun stronglyConnectedComponents(): List<List<ModuleId>> = componentsDependenciesFirst(moduleIds, edges)
}

private fun makeOrderEdgesOf(module: LoadedModule, graph: ModuleGraph): Set<ModuleId> {
    val languages = linkedSetOf<ModuleId>()
    val pending = ArrayDeque(graph.usedAndEngagedLanguagesOf(module.id))
    while (pending.isNotEmpty()) {
        val next = pending.removeFirst()
        if (languages.add(next)) {
            (graph.module(next)?.deps as? LanguageDeps)?.let { pending.addAll(it.extendedLanguages()) }
        }
    }

    val referenced = buildList {
        addAll(graph.directNeedsOf(module))
        addAll(graph.generationPlanGeneratorsOf(module.id))
        when (val deps = module.deps) {
            is DevKitDeps -> {}
            is ModelModuleDeps -> addAll(deps.allDependencies())
        }
        for (language in languages) {
            add(language)
            (graph.module(language)?.deps as? LanguageDeps)?.let { addAll(it.generators()) }
            graph.runtimesOf(language).mapTo(this) { it.id }
        }
    }
    return referenced.filter { graph.module(it) != null && it != module.id }.toSet()
}

/** Tarjan's algorithm; components come out in reverse topological order (dependencies first). */
private fun componentsDependenciesFirst(
    nodes: List<ModuleId>,
    edges: Map<ModuleId, Set<ModuleId>>,
): List<List<ModuleId>> {
    val index = mutableMapOf<ModuleId, Int>()
    val lowLink = mutableMapOf<ModuleId, Int>()
    val onStack = mutableSetOf<ModuleId>()
    val stack = ArrayDeque<ModuleId>()
    val result = mutableListOf<List<ModuleId>>()
    var counter = 0

    fun visit(node: ModuleId) {
        index[node] = counter
        lowLink[node] = counter
        counter++
        stack.addLast(node)
        onStack.add(node)
        for (next in edges.getValue(node)) {
            if (next !in index) {
                visit(next)
                lowLink[node] = minOf(lowLink.getValue(node), lowLink.getValue(next))
            } else if (next in onStack) {
                lowLink[node] = minOf(lowLink.getValue(node), index.getValue(next))
            }
        }
        if (lowLink[node] == index[node]) {
            val component = mutableListOf<ModuleId>()
            do {
                val member = stack.removeLast()
                onStack.remove(member)
                component.add(member)
            } while (member != node)
            result.add(component)
        }
    }

    nodes.forEach { if (it !in index) visit(it) }
    return result
}
