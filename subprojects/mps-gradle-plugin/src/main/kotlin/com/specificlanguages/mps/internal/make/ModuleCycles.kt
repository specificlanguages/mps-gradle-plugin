package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.modelparser.JavaCompile
import com.specificlanguages.mps.modelparser.ModuleDescriptor
import com.specificlanguages.mps.modelparser.ModuleKind
import org.gradle.api.GradleException

/**
 * Modules that depend on each other cyclically and are therefore made together by one make task; a single module if it
 * is in no cycle. MPS calls these module cycles too. A language and its generators count as one module.
 */
internal class ModuleCycle(
    /** The modules to make, sorted by name. */
    val modules: List<ModuleDescriptor>,
    /** The name of the build that lists the modules. */
    val buildName: String,
    /** The modules that the make task loads without making them. */
    val dependencies: List<ModuleDescriptor>,
    /** Cycles whose make tasks must run before the make task of this one. */
    val cyclesBefore: List<ModuleCycle>,
    /** Whether the make task loads a module that the build solution make task makes. */
    val loadsModulesMadeElsewhere: Boolean,
)

/**
 * Modules and the edges between them, for make tasks.
 *
 * Edges come from module descriptors only: dependencies, used languages, extended languages, language runtimes,
 * generator dependencies and external templates, and devkits. A module that uses a language exported by a devkit among
 * [modules] is treated as using the devkit, since module descriptors don't record used devkits. Generators are folded
 * into their languages. References to modules outside [modules] are dropped.
 */
internal class ModuleDependencyGraph(modules: Collection<ModuleDescriptor>) {
    /** Modules (without generators) by ID. */
    val modules: Map<String, ModuleDescriptor> = modules.associateBy { it.id() }

    /** Generator ID to the ID of its language. */
    private val languageOf: Map<String, String> =
        modules.flatMap { module -> module.generators().map { it.id() to module.id() } }.toMap()

    private val edges: Map<String, Set<String>> = this.modules.keys.associateWith(::directEdges)

    /** Modules reachable from [start] (IDs), without [start] itself. */
    fun reachableFrom(start: Collection<String>): Set<String> {
        val reachable = linkedSetOf<String>()
        val pending = ArrayDeque(start.flatMap(edges::getValue))
        while (pending.isNotEmpty()) {
            val next = pending.removeFirst()
            if (next in start || !reachable.add(next)) continue
            pending.addAll(edges.getValue(next))
        }
        return reachable
    }

    /** Strongly connected components, dependencies first. */
    fun stronglyConnectedComponents(): List<List<String>> = stronglyConnectedComponents(modules.keys.toList(), edges)

    /** The modules that the descriptor of [id] (or of its generators) refers to. */
    fun declaredEdges(id: String): Set<String> {
        val referenced =
            modules.getValue(id).allModules().flatMap { module ->
                module.dependencies() +
                    module.usedLanguages() +
                    module.extendedLanguages() +
                    module.runtimes() +
                    module.externalTemplateGenerators() +
                    module.exportedSolutions() +
                    module.extendedDevKits()
            }
        return referenced.mapNotNull { languageOf[it] ?: it.takeIf(modules::containsKey) }.filter { it != id }.toSet()
    }

    /** [declaredEdges] and the devkits that export a language that [id] uses. */
    private fun directEdges(id: String): Set<String> {
        val usedLanguages = modules.getValue(id).allModules().flatMap { it.usedLanguages() }.toSet()
        val devkits =
            modules.values
                .filter { it.kind() == ModuleKind.DEVKIT && it.exportedLanguages().any(usedLanguages::contains) }
                .map { it.id() }
        return declaredEdges(id) + devkits.filter { it != id }
    }
}

/** Fails if a module that a build lists ([buildOf] maps its ID to the build) refers to a module that no build lists. */
private fun checkDependenciesListedByBuilds(
    graph: ModuleDependencyGraph,
    modules: Map<String, ModuleDescriptor>,
    buildOf: Map<String, String>,
) {
    val missing = buildOf.keys.flatMap { id -> graph.declaredEdges(id).filter { it !in buildOf }.map { id to it } }
    if (missing.isNotEmpty()) {
        throw GradleException(
            missing.joinToString("\n") { (id, needed) ->
                "Module ${modules.getValue(id).name()} of build ${buildOf[id]} needs ${modules.getValue(needed).name()} " +
                    "(${modules.getValue(needed).file()}), which is a module of the MPS project but not part of any " +
                    "build. Add it to the build."
            }
        )
    }
}

/**
 * The module cycles of the modules that the builds list ([modulesByBuild]), dependencies first.
 *
 * [projectModules] are the other modules of the MPS project. The descriptor of a module that a build lists must not
 * refer to one that no build lists: the build language would reject that build too. Modules in [madeElsewhere] (IDs)
 * belong to no cycle.
 *
 * Modules that [isMade] rejects belong to no cycle but are loaded by make tasks that need them.
 */
internal fun planModuleCycles(
    modulesByBuild: Map<String, List<ModuleDescriptor>>,
    projectModules: Collection<ModuleDescriptor> = emptyList(),
    madeElsewhere: Set<String> = emptySet(),
): List<ModuleCycle> {
    val buildOf = linkedMapOf<String, String>()
    val modules = linkedMapOf<String, ModuleDescriptor>()
    for ((build, descriptors) in modulesByBuild) {
        for (descriptor in descriptors) {
            val existing = modules.putIfAbsent(descriptor.id(), descriptor)
            if (existing != null) {
                throw GradleException(
                    "Module ${descriptor.name()} is part of builds ${buildOf[descriptor.id()]} and $build. A module " +
                        "can be made by one build only."
                )
            }
            buildOf[descriptor.id()] = build
        }
    }
    for (descriptor in projectModules) modules.putIfAbsent(descriptor.id(), descriptor)

    val graph = ModuleDependencyGraph(modules.values)

    checkDependenciesListedByBuilds(graph, modules, buildOf)

    val cycleByModule = mutableMapOf<String, ModuleCycle>()
    val cycles = mutableListOf<ModuleCycle>()
    for (component in graph.stronglyConnectedComponents()) {
        val targets =
            component
                .filter { it in buildOf && it !in madeElsewhere }
                .map(modules::getValue)
                .filter { it.isMade() }
                .sortedBy { it.name() }
        if (targets.isEmpty()) continue
        val builds = targets.map { buildOf.getValue(it.id()) }.toSet()
        if (builds.size > 1) {
            throw GradleException(
                "Modules ${targets.joinToString { it.name() }} depend on each other cyclically but belong to " +
                    "different builds (${builds.joinToString()})."
            )
        }
        // Components come dependencies first, so the cycles that this one depends on already exist.
        val reachable = graph.reachableFrom(targets.map { it.id() })
        val cycle =
            ModuleCycle(
                modules = targets,
                buildName = builds.single(),
                dependencies = reachable.map(modules::getValue),
                cyclesBefore = reachable.mapNotNull(cycleByModule::get).distinct(),
                loadsModulesMadeElsewhere = reachable.any(madeElsewhere::contains),
            )
        cycles.add(cycle)
        component.forEach { cycleByModule[it] = cycle }
    }
    return cycles
}

/**
 * Whether a make task generates and compiles the module. Devkits, modules whose classes come from elsewhere (`ext`),
 * and modules without a facet that MPS generates into are only loaded.
 */
internal fun ModuleDescriptor.isMade() =
    kind() != ModuleKind.DEVKIT &&
        javaFacet()?.compile() != JavaCompile.EXT &&
        allModules().any { it.hasGenerationTarget() }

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
