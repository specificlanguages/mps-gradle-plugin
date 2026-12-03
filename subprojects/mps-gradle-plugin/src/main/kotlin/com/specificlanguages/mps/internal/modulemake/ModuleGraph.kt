package com.specificlanguages.mps.internal.modulemake

/**
 * A module make: the modules of one module cycle (a single module unless modules depend on each other cyclically).
 * A language and its generators count as one module.
 */
internal class MakeUnit(
    /** The modules to make, sorted by name. Generators are reached through their languages. */
    val targets: List<ModuleDescriptor>,
    /** The name of the build that owns the targets. */
    val buildName: String,
) {
    val taskName: String = if (targets.size == 1) "make_${targets[0].name}" else "make_${targets[0].name}_cycle"

    /** Modules of the same Gradle project this make needs loaded, other than [targets]; computed by [ModuleGraph]. */
    var closure: List<ModuleDescriptor> = emptyList()
        internal set

    /** Makes that must run before this one. */
    var dependencies: List<MakeUnit> = emptyList()
        internal set
}

/**
 * The modules of the opted-in builds of a Gradle project and the module makes computed from them.
 *
 * Edges between modules come from module descriptors only: dependencies, used languages, extended languages, language
 * runtimes, generator dependencies and external templates, and devkits. A module that uses a language exported by a
 * devkit of the project is treated as using the devkit, since module descriptors don't record used devkits.
 *
 * Modules in [generatedElsewhere] (UUIDs) get no make; other makes may still need them loaded.
 */
internal class ModuleGraph(
    modulesByBuild: Map<String, List<ModuleDescriptor>>,
    private val generatedElsewhere: Set<String> = emptySet(),
) {
    /** Top-level modules (no generators) by UUID. */
    private val modules: Map<String, ModuleDescriptor>
    private val buildOf: Map<String, String>
    /** Generator UUID to the UUID of its language. */
    private val ownerOf: Map<String, String>
    private val edges: Map<String, Set<String>>
    private val unitByModule: Map<String, MakeUnit>

    val units: List<MakeUnit>

    init {
        val modules = linkedMapOf<String, ModuleDescriptor>()
        val buildOf = mutableMapOf<String, String>()
        val ownerOf = mutableMapOf<String, String>()
        for ((build, descriptors) in modulesByBuild) {
            for (descriptor in descriptors) {
                val existing = modules[descriptor.uuid]
                if (existing != null) {
                    throw IllegalStateException(
                        "Module ${descriptor.name} (${descriptor.uuid}) is part of builds ${buildOf[descriptor.uuid]} and " +
                                "$build (${existing.file} and ${descriptor.file}). A module can be made by one build only."
                    )
                }
                modules[descriptor.uuid] = descriptor
                buildOf[descriptor.uuid] = build
                descriptor.generators.forEach { ownerOf[it.uuid] = descriptor.uuid }
            }
        }
        this.modules = modules
        this.buildOf = buildOf
        this.ownerOf = ownerOf

        val edges = modules.keys.associateWith(::directEdges)
        val components = stronglyConnectedComponents(modules.keys.toList(), edges)

        val unitByModule = mutableMapOf<String, MakeUnit>()
        val units = mutableListOf<MakeUnit>()
        for (component in components) {
            val targets = component.map { modules.getValue(it) }.filter { it.isMade() }.sortedBy { it.name }
            if (targets.isEmpty()) continue
            val builds = targets.map { buildOf.getValue(it.uuid) }.toSet()
            if (builds.size > 1) {
                throw IllegalStateException(
                    "Modules ${targets.joinToString { it.name }} depend on each other cyclically but belong to " +
                            "different builds (${builds.joinToString()})."
                )
            }
            val unit = MakeUnit(targets, builds.single())
            units.add(unit)
            component.forEach { unitByModule[it] = unit }
        }

        this.edges = edges
        this.unitByModule = unitByModule
        for (unit in units) {
            val reachable = reachableFrom(unit.targets.map { it.uuid }.toSet())
            unit.closure = reachable.map { modules.getValue(it) }
            unit.dependencies = reachable.mapNotNull { unitByModule[it] }.filter { it !== unit }.distinct()
        }
        this.units = units
    }

    /** Modules reachable from [start] (UUIDs), excluding [start] itself. */
    private fun reachableFrom(start: Set<String>): Set<String> {
        val reachable = linkedSetOf<String>()
        val pending = ArrayDeque(start.flatMap { edges.getValue(it) })
        while (pending.isNotEmpty()) {
            val next = pending.removeFirst()
            if (next in start || !reachable.add(next)) continue
            pending.addAll(edges.getValue(next))
        }
        return reachable
    }

    /** The makes of the modules that the module [uuid] needs. */
    fun makesNeededBy(uuid: String): List<MakeUnit> =
        reachableFrom(setOf(uuid)).mapNotNull { unitByModule[it] }.distinct()

    /**
     * Every module of the opted-in builds, including those that get no make (devkits, `compile="ext"`, modules
     * generated elsewhere).
     */
    val allModules: Collection<ModuleDescriptor> get() = modules.values

    /** UUIDs of [allModules]. */
    val moduleIds: Set<String> get() = modules.keys

    private fun ModuleDescriptor.isMade() =
        kind != ModuleKind.DEVKIT && javaCompile != JavaCompile.EXT && uuid !in generatedElsewhere

    private fun internal(id: String): String? = ownerOf[id] ?: id.takeIf { it in modules }

    private fun directEdges(id: String): Set<String> {
        val module = modules.getValue(id)
        val referenced = mutableListOf<String>()
        for (m in module.allModules) {
            referenced += m.dependencies
            referenced += m.usedLanguages
            referenced += m.extendedLanguages
            referenced += m.runtimes
            referenced += m.externalTemplateGenerators
            referenced += m.exportedSolutions
            referenced += m.extendedDevKits
        }
        val usedLanguages = module.allModules.flatMap { it.usedLanguages }.filter { it in modules }.toSet()
        if (usedLanguages.isNotEmpty()) {
            for (devkit in modules.values) {
                if (devkit.kind == ModuleKind.DEVKIT && devkit.exportedLanguages.any { it in usedLanguages }) {
                    referenced += devkit.uuid
                }
            }
        }
        return referenced.mapNotNull(::internal).filter { it != id }.toSet()
    }
}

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
