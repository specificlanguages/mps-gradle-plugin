package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.deps.ModuleId
import java.io.File

/**
 * The modules in a closure computed by [ModuleGraph]: [modules] are those of the graph, sorted by descriptor file and
 * ID, and [external] are the IDs of the **external modules** and used languages that the graph doesn't have, whose
 * needs are therefore not followed.
 */
internal class ModuleClosure(val modules: List<LoadedModule>, val external: Set<ModuleId>) {
    /** The descriptor files of [modules], without duplicates: a language and its generators share one. */
    val files: List<File>
        get() = modules.map { it.file.toFile() }.distinct()
}
