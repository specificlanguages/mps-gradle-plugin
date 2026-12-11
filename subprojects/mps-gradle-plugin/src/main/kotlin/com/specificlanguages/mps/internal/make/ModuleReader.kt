package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.modelparser.ModelLanguages
import com.specificlanguages.mps.modelparser.ModuleDescriptor
import com.specificlanguages.mps.modelparser.ModuleDescriptors
import java.io.File

/**
 * Reads module descriptors through [read] and the languages and devkits that the models of the modules use through
 * [modelLanguages], each module once.
 */
internal class ModuleReader(private val read: FileReader, private val modelLanguages: ModelLanguagesReader) {
    private val descriptors = mutableMapOf<File, ModuleDescriptor?>()
    private val languagesRead = mutableSetOf<String>()
    private val languages = mutableMapOf<String, ModelLanguages>()

    /** The modules that [files] describe, without duplicates. Descriptors that don't exist are left out. */
    fun modules(files: Collection<File>): List<ModuleDescriptor> =
        files
            .mapNotNull { file ->
                val normalized = file.absoluteFile.normalize()
                val key = normalized.canonicalFile
                if (key !in descriptors) {
                    descriptors[key] = read(normalized)?.let { ModuleDescriptors.parse(normalized.toPath(), it) }
                }
                descriptors[key]
            }
            .distinct()

    /** The graph of [modules]. */
    fun graph(modules: Collection<ModuleDescriptor>): ModuleGraph {
        readLanguages(modules)
        return ModuleGraph(modules, languages.toMap())
    }

    /**
     * The graph of [start] and the modules of [descriptors] that they reach. [descriptors] has the descriptor files of
     * modules by module ID, a language's for its generators. A module reaches the modules whose IDs are in its
     * descriptor, in the descriptors of its generators and in the headers of their models, and the modules that those
     * reach in turn. The closures of [ModuleGraph] follow a part of these references only.
     */
    fun reachableGraph(start: Collection<ModuleDescriptor>, descriptors: Map<String, File>): ModuleGraph {
        val reached = linkedSetOf<ModuleDescriptor>()
        var next = start.toList()
        while (next.isNotEmpty()) {
            reached.addAll(next)
            readLanguages(next)
            next = modules(next.flatMap(::references).mapNotNull(descriptors::get)).filter { it !in reached }
        }
        return graph(reached)
    }

    /**
     * Reads the languages and devkits that the models of the modules of [modules] not read before use, in one batch.
     */
    private fun readLanguages(modules: Collection<ModuleDescriptor>) {
        val unread = modules.filter { it.id() !in languagesRead }
        if (unread.isEmpty()) return
        languages.putAll(modelLanguages(unread))
        unread.flatMap { it.allModules() }.mapTo(languagesRead) { it.id() }
    }

    /** The module IDs in the descriptors of [module] and its generators and in the headers of their models. */
    private fun references(module: ModuleDescriptor): List<String> =
        module.allModules().flatMap { part ->
            val used = languages[part.id()]
            part.dependencies() +
                part.extendedLanguages() +
                part.runtimes() +
                part.externalTemplateGenerators() +
                part.exportedLanguages() +
                part.exportedSolutions() +
                part.extendedDevKits() +
                used?.languages().orEmpty() +
                used?.devKits().orEmpty() +
                used?.engagedLanguages().orEmpty()
        }
}
