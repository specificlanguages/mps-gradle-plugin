package com.specificlanguages.mps.internal.modulemake

import org.gradle.api.GradleException

/**
 * Modules that depend on each other cyclically and are therefore made together by one module make; a single module
 * if it is in no cycle. MPS calls these module cycles too. A language and its generators count as one module.
 */
internal class ModuleCycle(
    /** The modules to make, sorted by name. Generators are reached through their languages. */
    val targets: List<ModuleDescriptor>,
    /** The name of the build that lists the targets. */
    val buildName: String,
    /** Modules of the same Gradle project the make needs loaded, other than [targets]. */
    val closure: List<ModuleDescriptor>,
    /** Cycles whose makes must run before the make of this one. */
    val dependencies: List<ModuleCycle>,
)

/**
 * Modules and the edges between them.
 *
 * Edges come from module descriptors only: dependencies, used languages, extended languages, language runtimes,
 * generator dependencies and external templates, and devkits. A module that uses a language exported by a devkit
 * among [modules] is treated as using the devkit, since module descriptors don't record used devkits. Generators are
 * folded into their languages. References to modules outside [modules] are dropped.
 */
internal class ModuleDependencyGraph(modules: Collection<ModuleDescriptor>) {
    /** Top-level modules (no generators) by UUID. */
    val modules: Map<String, ModuleDescriptor> = modules.associateBy { it.uuid }

    /** Generator UUID to the UUID of its language. */
    private val ownerOf: Map<String, String> =
        modules.flatMap { module -> module.generators.map { it.uuid to module.uuid } }.toMap()

    private val edges: Map<String, Set<String>> = this.modules.keys.associateWith(::directEdges)

    /** The modules [id] refers to directly. */
    fun edges(id: String): Set<String> = edges.getValue(id)

    /** Modules reachable from [start] (UUIDs), excluding [start] itself. */
    fun reachableFrom(start: Collection<String>): Set<String> {
        val reachable = linkedSetOf<String>()
        val pending = ArrayDeque(start.flatMap(::edges))
        while (pending.isNotEmpty()) {
            val next = pending.removeFirst()
            if (next in start || !reachable.add(next)) continue
            pending.addAll(edges(next))
        }
        return reachable
    }

    /** Strongly connected components, dependencies first. */
    fun stronglyConnectedComponents(): List<List<String>> = stronglyConnectedComponents(modules.keys.toList(), edges)

    private fun internal(id: String): String? = ownerOf[id] ?: id.takeIf { it in modules }

    /** The modules that the descriptor of [id] (or of its generators) refers to. */
    fun declaredEdges(id: String): Set<String> {
        val referenced = mutableListOf<String>()
        for (m in modules.getValue(id).allModules) {
            referenced += m.dependencies
            referenced += m.usedLanguages
            referenced += m.extendedLanguages
            referenced += m.runtimes
            referenced += m.externalTemplateGenerators
            referenced += m.exportedSolutions
            referenced += m.extendedDevKits
        }
        return referenced.mapNotNull(::internal).filter { it != id }.toSet()
    }

    /** [declaredEdges] and the devkits that export a language that [id] uses. */
    private fun directEdges(id: String): Set<String> {
        val usedLanguages = modules.getValue(id).allModules.flatMap { it.usedLanguages }.filter { it in modules }.toSet()
        val devkits = modules.values
            .filter { it.kind == ModuleKind.DEVKIT && it.exportedLanguages.any(usedLanguages::contains) }
            .map { it.uuid }
        return declaredEdges(id) + devkits.filter { it != id }
    }
}

/**
 * The module cycles of the modules that the builds list ([modulesByBuild]), dependencies first.
 *
 * [projectModules] are the modules of the MPS project. The descriptor of a module that a build lists must not refer to
 * one that no build lists: the build language would also reject that build.
 *
 * Devkits and modules whose classes come from elsewhere (`ext`) get no make but stay in closures.
 */
internal fun planModuleCycles(
    modulesByBuild: Map<String, List<ModuleDescriptor>>,
    projectModules: List<ModuleDescriptor> = emptyList(),
): List<ModuleCycle> {
    val buildOf = linkedMapOf<String, String>()
    val modules = linkedMapOf<String, ModuleDescriptor>()
    for ((build, descriptors) in modulesByBuild) {
        for (descriptor in descriptors) {
            val existing = modules[descriptor.uuid]
            if (existing != null) {
                throw GradleException(
                    "Module ${descriptor.name} (${descriptor.uuid}) is part of builds ${buildOf[descriptor.uuid]} and " +
                            "$build (${existing.file} and ${descriptor.file}). A module can be made by one build only."
                )
            }
            modules[descriptor.uuid] = descriptor
            buildOf[descriptor.uuid] = build
        }
    }
    val listed = modules.keys.toSet()
    for (descriptor in projectModules) modules.putIfAbsent(descriptor.uuid, descriptor)

    val graph = ModuleDependencyGraph(modules.values)

    val unlisted = modules.keys - listed
    val missing = listed.flatMap { id -> graph.declaredEdges(id).filter { it in unlisted }.map { id to it } }
    if (missing.isNotEmpty()) {
        throw GradleException(missing.joinToString("\n") { (id, target) ->
            "Module ${modules.getValue(id).name} of build ${buildOf[id]} needs ${modules.getValue(target).name} " +
                    "(${modules.getValue(target).file}), which is a module of the MPS project but not part of any " +
                    "build. Add it to the build."
        })
    }

    val cycleByModule = mutableMapOf<String, ModuleCycle>()
    val cycles = mutableListOf<ModuleCycle>()
    for (component in graph.stronglyConnectedComponents()) {
        val targets = component.filter { it in listed }.map { modules.getValue(it) }.filter { it.isMade() }
            .sortedBy { it.name }
        if (targets.isEmpty()) continue
        val builds = targets.map { buildOf.getValue(it.uuid) }.toSet()
        if (builds.size > 1) {
            throw GradleException(
                "Modules ${targets.joinToString { it.name }} depend on each other cyclically but belong to " +
                        "different builds (${builds.joinToString()})."
            )
        }
        // Components come dependencies first, so the cycles this one depends on already exist.
        val reachable = graph.reachableFrom(targets.map { it.uuid })
        val cycle = ModuleCycle(
            targets = targets,
            buildName = builds.single(),
            closure = reachable.map { modules.getValue(it) },
            dependencies = reachable.mapNotNull { cycleByModule[it] }.distinct(),
        )
        cycles.add(cycle)
        component.forEach { cycleByModule[it] = cycle }
    }
    return cycles
}

/**
 * Whether a make generates and compiles the module. Devkits and modules whose classes come from elsewhere (`ext`) are
 * only loaded.
 */
internal fun ModuleDescriptor.isMade() = kind != ModuleKind.DEVKIT && javaCompile != JavaCompile.EXT

/** Tarjan's algorithm; components come out in reverse topological order (dependencies first). */
private fun stronglyConnectedComponents(nodes: List<String>, edges: Map<String, Set<String>>): List<List<String>> {
    val index = mutableMapOf<String, Int>()
    val lowLink = mutableMapOf<String, Int>()
    val onStack = mutableSetOf<String>()
    val stack = ArrayDeque<String>()
    val result = mutableListOf<List<String>>()
    var counter = 0

    fun visit(node: String) {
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
            val component = mutableListOf<String>()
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
