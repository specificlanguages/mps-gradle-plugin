package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.modelparser.DevKit
import com.specificlanguages.mps.modelparser.Language
import com.specificlanguages.mps.modelparser.ModelModule
import com.specificlanguages.mps.modelparser.ModuleDescriptor
import com.specificlanguages.mps.modelparser.ModuleId

/**
 * The make-order scheduling graph of the **own modules** in [graph], as MPS orders the modules that it makes
 * (`ModulesCluster.fillEdges`):
 * - the languages a module extends;
 * - the languages it uses or its models engage on generation, with the languages that these extend, and their
 *   generators;
 * - its dependencies of every scope, the generators whose templates it uses, and the devkits that its models use;
 * - for a generator, its language and the runtimes of its language, which MPS counts as dependencies of a generator;
 * - the runtimes of the languages it uses or engages, including those of the languages they extend and generate into;
 * - for a devkit, the solutions it exports and the devkits it extends.
 *
 * Edges lead only to modules of [graph], so the dependencies of a dependency come in through the edges of the
 * dependency, and the languages that a language extends only if the graph has the language. As in MPS, the languages
 * that the generators of a used language use are no edges of a module: they come in through the edges of those
 * generators. A language is not made after its own runtimes, nor after its generators.
 *
 * MPS orders only generators after the languages that their models engage and the generators of these languages, other
 * modules only after the runtimes of these languages. The plugin orders every module after them, because generating the
 * module runs the generators of these languages, so its make task needs their make tasks to have run.
 */
internal class MakeOrder(graph: ModuleGraph) {
    private val moduleIds: List<ModuleId> = graph.modules.map { it.id() }
    private val edges: Map<ModuleId, Set<ModuleId>> =
        graph.modules.associate { module -> module.id() to makeOrderEdgesOf(module, graph) }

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

private fun makeOrderEdgesOf(module: ModuleDescriptor, graph: ModuleGraph): Set<ModuleId> {
    val languages = linkedSetOf<ModuleId>()
    val pending = ArrayDeque(graph.usedAndEngagedLanguagesOf(module.id()))
    while (pending.isNotEmpty()) {
        val next = pending.removeFirst()
        if (languages.add(next)) {
            (graph.module(next) as? Language)?.let { pending.addAll(it.extendedLanguages()) }
        }
    }

    val referenced = buildList {
        addAll(graph.directNeedsOf(module))
        when (module) {
            is DevKit -> {}
            is ModelModule -> addAll(module.allDependencies())
        }
        for (language in languages) {
            add(language)
            (graph.module(language) as? Language)?.let { addAll(it.generators()) }
            graph.runtimesOf(language).mapTo(this) { it.id() }
        }
    }
    return referenced.filter { graph.module(it) != null && it != module.id() }.toSet()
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
