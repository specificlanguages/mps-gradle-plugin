package com.specificlanguages.mps.internal.modulemake

import com.specificlanguages.mps.modelparser.JavaCompile
import com.specificlanguages.mps.modelparser.ModuleDescriptor
import com.specificlanguages.mps.modelparser.ModuleKind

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
    private fun edges(id: String): Set<String> = edges.getValue(id)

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

    /** The top-level module among [modules] that [id] is or (for a generator) belongs to, if any. */
    private fun topLevelModule(id: String): String? = ownerOf[id] ?: id.takeIf { it in modules }

    /** The modules that the descriptor of [id] (or of its generators) refers to. */
    private fun declaredEdges(id: String): Set<String> {
        val referenced = mutableListOf<String>()
        for (m in modules.getValue(id).allModules()) {
            referenced += m.dependencies
            referenced += m.usedLanguages
            referenced += m.extendedLanguages
            referenced += m.runtimes
            referenced += m.externalTemplateGenerators
            referenced += m.exportedSolutions
            referenced += m.extendedDevKits
        }
        return referenced.mapNotNull(::topLevelModule).filter { it != id }.toSet()
    }

    /** [declaredEdges] and the devkits that export a language that [id] uses. */
    private fun directEdges(id: String): Set<String> {
        val usedLanguages = modules.getValue(id).allModules().flatMap { it.usedLanguages }
            .filter { it in modules }.toSet()
        val devkits = modules.values
            .filter { it.kind == ModuleKind.DEVKIT && it.exportedLanguages.any(usedLanguages::contains) }
            .map { it.uuid }
        return declaredEdges(id) + devkits.filter { it != id }
    }
}

/**
 * Whether a make generates and compiles the module. Devkits and modules whose classes come from elsewhere (`ext`) are
 * only loaded.
 */
internal fun ModuleDescriptor.isMade() = kind != ModuleKind.DEVKIT && javaCompile != JavaCompile.EXT
