package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.modelparser.DevKit
import com.specificlanguages.mps.modelparser.ModelLanguageImports
import com.specificlanguages.mps.modelparser.ModelModule
import com.specificlanguages.mps.modelparser.ModelXmlParser
import com.specificlanguages.mps.modelparser.ModuleDescriptor
import com.specificlanguages.mps.modelparser.ModuleId
import java.io.File
import org.gradle.api.GradleException
import org.gradle.api.provider.MapProperty
import org.gradle.api.provider.ProviderFactory
import org.gradle.api.provider.ValueSource
import org.gradle.api.provider.ValueSourceParameters

/**
 * Reads the languages and devkits that the models of modules use, and the languages that they engage on generation, by
 * module ID.
 */
internal typealias ModelLanguageImportsReader = (Collection<ModuleDescriptor>) -> Map<ModuleId, ModelLanguageImports>

/** Reads the model files directly. */
internal val readModelLanguageImportsFromDisk: ModelLanguageImportsReader = { modules ->
    readModelLanguageImports(modelRootsById(modules))
}

/**
 * Reads the model files in a [ModelLanguageImportsSource] of [providers]. Gradle doesn't record files that a value
 * source reads as inputs of the configuration cache. It obtains the value again when it checks whether it can reuse a
 * cached configuration, and reuses it if the value is the same: editing a model invalidates the configuration cache
 * only if the edit changes the languages or devkits that the model uses or the languages that it engages.
 */
internal fun gradleModelLanguageImportsReader(providers: ProviderFactory): ModelLanguageImportsReader = { modules ->
    providers.of(ModelLanguageImportsSource::class.java) { parameters.modelRoots.set(modelRootsById(modules)) }.get()
}

/** The directories of the `default` model roots of [modules], as paths, by module ID. */
private fun modelRootsById(modules: Collection<ModuleDescriptor>): Map<ModuleId, List<String>> =
    modules.associate { module ->
        val roots =
            when (module) {
                is DevKit -> emptyList()
                is ModelModule -> module.defaultModelRootDirectories()
            }
        module.id() to roots.map { it.toString() }
    }

/**
 * The languages and devkits that the models in the model roots of each module use, and the languages that they engage
 * on generation, by module ID. Modules whose models use and engage none are left out.
 */
private fun readModelLanguageImports(modelRoots: Map<ModuleId, List<String>>): Map<ModuleId, ModelLanguageImports> =
    modelRoots
        .mapValues { (_, roots) ->
            val languages = sortedSetOf<ModuleId>()
            val devKits = sortedSetOf<ModuleId>()
            val engagedLanguages = sortedSetOf<ModuleId>()
            for (file in roots.flatMap { modelFiles(File(it)) }) {
                val used = ModelXmlParser.readLanguageImports(file.toPath())
                languages.addAll(used.languages())
                devKits.addAll(used.devKits())
                engagedLanguages.addAll(used.engagedLanguages())
            }
            ModelLanguageImports(languages, devKits, engagedLanguages)
        }
        .filterValues { it != ModelLanguageImports.NONE }

internal const val FILE_PER_ROOT_HEADER = ".model"

/**
 * The files in [directory] and below with model headers: `.mps` files and the `.model` header files of the
 * file-per-root persistence. Fails on binary models (`.mpb`). Lists directories with `File.listFiles`, which the
 * configuration cache records as an input outside a value source.
 */
internal fun modelFiles(directory: File): List<File> {
    val header = directory.resolve(FILE_PER_ROOT_HEADER)
    if (header.isFile) return listOf(header)
    val result = mutableListOf<File>()
    for (child in directory.listFiles().orEmpty().sortedBy { it.name }) {
        when {
            child.isDirectory -> result += modelFiles(child)
            child.name.endsWith(".mpb") ->
                throw GradleException("$child is a model in binary persistence, which is not supported.")
            child.name.endsWith(".mps") -> result += child
        }
    }
    return result
}

/**
 * The languages and devkits that the models of modules use, and the languages that they engage on generation, by module
 * ID; see [gradleModelLanguageImportsReader].
 */
internal abstract class ModelLanguageImportsSource :
    ValueSource<Map<ModuleId, ModelLanguageImports>, ModelLanguageImportsSource.Parameters> {
    interface Parameters : ValueSourceParameters {
        /** The model root directories of each module, by module ID. */
        val modelRoots: MapProperty<ModuleId, List<String>>
    }

    override fun obtain(): Map<ModuleId, ModelLanguageImports> = readModelLanguageImports(parameters.modelRoots.get())
}
