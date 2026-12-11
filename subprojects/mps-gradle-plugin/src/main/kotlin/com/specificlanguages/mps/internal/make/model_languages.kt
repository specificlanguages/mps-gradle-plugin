package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.modelparser.ModelLanguages
import com.specificlanguages.mps.modelparser.ModelXmlParser
import com.specificlanguages.mps.modelparser.ModuleDescriptor
import java.io.File
import org.gradle.api.GradleException
import org.gradle.api.provider.MapProperty
import org.gradle.api.provider.ProviderFactory
import org.gradle.api.provider.ValueSource
import org.gradle.api.provider.ValueSourceParameters

/**
 * Reads the languages and devkits that the models of modules and their generators use, and the languages that they
 * engage on generation, by module ID.
 */
internal typealias ModelLanguagesReader = (Collection<ModuleDescriptor>) -> Map<String, ModelLanguages>

/** Reads the model files directly. */
internal val readModelLanguagesFromDisk: ModelLanguagesReader = { modules ->
    readModelLanguages(modelRootsById(modules))
}

/**
 * Reads the model files in a [ModelLanguagesSource] of [providers]. Gradle doesn't record files that a value source
 * reads as inputs of the configuration cache. It obtains the value again when it checks whether it can reuse a cached
 * configuration, and reuses it if the value is the same: editing a model invalidates the configuration cache only if
 * the edit changes the languages or devkits that the model uses.
 */
internal fun gradleModelLanguagesReader(providers: ProviderFactory): ModelLanguagesReader = { modules ->
    providers.of(ModelLanguagesSource::class.java) { parameters.modelRoots.set(modelRootsById(modules)) }.get()
}

/** The directories of the model roots that hold models, of [modules] and their generators, as paths, by module ID. */
private fun modelRootsById(modules: Collection<ModuleDescriptor>): Map<String, List<String>> =
    modules.flatMap { it.allModules() }.associate { part -> part.id() to part.modelDirectories().map { it.toString() } }

/**
 * The languages and devkits that the models in the model roots of each module use, and the languages that they engage
 * on generation, by module ID. Modules whose models use and engage none are left out.
 */
private fun readModelLanguages(modelRoots: Map<String, List<String>>): Map<String, ModelLanguages> =
    modelRoots
        .mapValues { (_, roots) ->
            val languages = sortedSetOf<String>()
            val devKits = sortedSetOf<String>()
            val engagedLanguages = sortedSetOf<String>()
            for (file in roots.flatMap { modelFiles(File(it)) }) {
                val used = ModelXmlParser.readLanguages(file.toPath())
                languages.addAll(used.languages())
                devKits.addAll(used.devKits())
                engagedLanguages.addAll(used.engagedLanguages())
            }
            ModelLanguages.of(languages, devKits, engagedLanguages)
        }
        .filterValues { it != ModelLanguages.NONE }

/**
 * The files in [directory] and below with model headers: `.mps` files and the `.model` header files of the
 * file-per-root persistence. Fails on binary models (`.mpb`). Lists directories with `File.listFiles`, which the
 * configuration cache records as an input outside a value source.
 */
internal fun modelFiles(directory: File): List<File> {
    val result = mutableListOf<File>()
    for (child in directory.listFiles().orEmpty().sortedBy { it.name }) {
        val header = child.resolve(".model")
        when {
            child.isDirectory && header.isFile -> result += header
            child.isDirectory -> result += modelFiles(child)
            child.name.endsWith(".mpb") ->
                throw GradleException("$child is a model in binary persistence, which is not supported.")
            child.name.endsWith(".mps") -> result += child
        }
    }
    return result
}

/** The languages and devkits that the models of modules use, by module ID; see [gradleModelLanguagesReader]. */
internal abstract class ModelLanguagesSource :
    ValueSource<Map<String, ModelLanguages>, ModelLanguagesSource.Parameters> {
    interface Parameters : ValueSourceParameters {
        /** The model root directories of each module, by module ID. */
        val modelRoots: MapProperty<String, List<String>>
    }

    override fun obtain(): Map<String, ModelLanguages> = readModelLanguages(parameters.modelRoots.get())
}
