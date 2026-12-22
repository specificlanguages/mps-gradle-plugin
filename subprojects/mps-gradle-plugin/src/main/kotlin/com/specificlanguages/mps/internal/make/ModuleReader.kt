package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.modelparser.DevKit
import com.specificlanguages.mps.modelparser.Generator
import com.specificlanguages.mps.modelparser.Language
import com.specificlanguages.mps.modelparser.ModelLanguageImports
import com.specificlanguages.mps.modelparser.ModuleDescriptor
import com.specificlanguages.mps.modelparser.ModuleDescriptors
import com.specificlanguages.mps.modelparser.ModuleId
import com.specificlanguages.mps.modelparser.Solution
import java.io.File

/**
 * Reads module descriptors through [read] and the languages and devkits that the models of the modules use or engage
 * through [modelLanguageImports], each module once.
 */
internal class ModuleReader(
    private val read: FileReader,
    private val modelLanguageImports: ModelLanguageImportsReader,
) {
    private val descriptors = mutableMapOf<File, List<ModuleDescriptor>>()
    private val languagesRead = mutableSetOf<ModuleId>()
    private val languages = mutableMapOf<ModuleId, ModelLanguageImports>()

    /** The top-level module that [file] describes, or `null` if [file] doesn't exist. */
    fun module(file: File): ModuleDescriptor? = modules(listOf(file)).firstOrNull()

    /** The modules that [files] describe, without duplicates. Descriptors that don't exist are left out. */
    fun modules(files: Collection<File>): List<ModuleDescriptor> =
        files
            .flatMap { file ->
                val normalized = file.absoluteFile.normalize()
                descriptors.getOrPut(normalized.canonicalFile) {
                    read(normalized)?.let { ModuleDescriptors.parse(normalized.toPath(), it) }.orEmpty()
                }
            }
            .distinct()

    /** The graph of [modules]. */
    fun graph(modules: Collection<ModuleDescriptor>): ModuleGraph {
        readLanguageImports(modules)
        return ModuleGraph(modules, languages.toMap())
    }

    /**
     * The graph of [start] and the modules of [descriptors] that they reach. [descriptors] has the descriptor files of
     * modules by module ID. A module reaches the modules whose IDs are in its descriptor and in the headers of its
     * models, and the modules that those reach in turn. [ModuleGraph] follows only some of these references when it
     * computes closures.
     */
    fun reachableGraph(start: Collection<ModuleDescriptor>, descriptors: Map<ModuleId, File>): ModuleGraph {
        val reached = linkedSetOf<ModuleDescriptor>()
        var next = start.toList()
        while (next.isNotEmpty()) {
            reached.addAll(next)
            readLanguageImports(next)
            next = modules(next.flatMap(::references).mapNotNull(descriptors::get)).filter { it !in reached }
        }
        return graph(reached)
    }

    /**
     * Reads the languages and devkits that the models of the modules of [modules] not read before use or engage, in one
     * batch.
     */
    private fun readLanguageImports(modules: Collection<ModuleDescriptor>) {
        val unread = modules.filter { it.id() !in languagesRead }
        if (unread.isEmpty()) return
        languages.putAll(modelLanguageImports(unread))
        unread.mapTo(languagesRead) { it.id() }
    }

    /** The module IDs in the descriptor of [module] and in the headers of its models. */
    private fun references(module: ModuleDescriptor): List<ModuleId> {
        val used = languages[module.id()]
        val descriptorReferences =
            when (module) {
                is Language ->
                    module.allDependencies() + module.extendedLanguages() + module.runtimes() + module.generators()
                is Generator -> module.allDependencies() + module.sourceLanguage() + module.externalTemplateGenerators()
                is Solution -> module.allDependencies()
                is DevKit -> module.exportedLanguages() + module.exportedSolutions() + module.extendedDevKits()
            }
        return descriptorReferences +
            used?.languages().orEmpty() +
            used?.devKits().orEmpty() +
            used?.engagedLanguages().orEmpty()
    }
}
