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
 * The module cycles of the modules that the builds list ([modulesByBuild]), dependencies first, in the make order of
 * [graph], which has the modules. Modules in [madeElsewhere] (IDs) belong to no cycle.
 *
 * Modules that [isMade] rejects belong to no cycle but are loaded by make tasks that need them.
 */
internal fun planModuleCycles(
    graph: ModuleGraph,
    modulesByBuild: Map<String, List<ModuleDescriptor>>,
    madeElsewhere: Set<String> = emptySet(),
): List<ModuleCycle> {
    val buildOf = linkedMapOf<String, String>()
    for ((build, descriptors) in modulesByBuild) {
        for (descriptor in descriptors) {
            val existing = buildOf.putIfAbsent(descriptor.id(), build)
            if (existing != null) {
                throw GradleException(
                    "Module ${descriptor.name()} is part of builds $existing and $build. A module can be made by " +
                        "one build only."
                )
            }
        }
    }
    val modules = graph.modules.associateBy { it.id() }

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
