package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.deps.ModuleId

/**
 * Pure directed-graph scheduling queries over a make-order graph of **own modules**: reachability along make-order
 * edges ([reachableFrom]) and dependencies-first **module cycle** detection ([stronglyConnectedComponents]).
 *
 * Built by [ModuleGraph.makeOrder], which supplies the MPS dependency adjacency map ([edges]) with every node as a key
 * and every edge target present in [edges].
 */
internal class MakeOrder(private val edges: Map<ModuleId, Set<ModuleId>>) {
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
    fun stronglyConnectedComponents(): List<List<ModuleId>> = componentsDependenciesFirst(edges)
}

/** Tarjan's algorithm; components come out in reverse topological order (dependencies first). */
private fun componentsDependenciesFirst(edges: Map<ModuleId, Set<ModuleId>>): List<List<ModuleId>> {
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

    edges.keys.forEach { if (it !in index) visit(it) }
    return result
}
