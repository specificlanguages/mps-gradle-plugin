package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.modelparser.ModelLanguageImports
import com.specificlanguages.mps.modelparser.ModelXmlParser
import com.specificlanguages.mps.modelparser.ModuleDescriptor
import com.specificlanguages.mps.modelparser.ModuleId
import java.io.File
import org.gradle.api.GradleException
import org.gradle.api.provider.MapProperty
import org.gradle.api.provider.ProviderFactory
import org.gradle.api.provider.ValueSource
import org.gradle.api.provider.ValueSourceParameters

/** Reads the languages and devkits that the models of modules use, by module ID. */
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
        module.id() to module.defaultModelRootDirectories().map { it.toString() }
    }

/**
 * The languages and devkits that the models in the model roots of each module use, by module ID. Modules whose models
 * use none are left out.
 */
private fun readModelLanguageImports(modelRoots: Map<ModuleId, List<String>>): Map<ModuleId, ModelLanguageImports> =
    modelRoots
        .mapValues { (_, roots) ->
            val languages = sortedSetOf<ModuleId>()
            val devKits = sortedSetOf<ModuleId>()
            for (file in roots.asSequence().flatMap { modelFiles(File(it)) }) {
                val used = ModelXmlParser.readLanguageImports(file.toPath())
                languages.addAll(used.languages())
                devKits.addAll(used.devKits())
            }
            ModelLanguageImports(languages, devKits)
        }
        .filterValues { it != ModelLanguageImports.NONE }

/**
 * The files below [root] with model headers: `.mps` files and the `.model` header files of the file-per-root
 * persistence. Fails on binary models (`.mpb`).
 */
private fun modelFiles(root: File): Sequence<File> =
    root
        .walkTopDown()
        .filter { it.isFile }
        .onEach {
            if (it.name.endsWith(".mpb")) {
                throw GradleException("$it is a model in binary persistence, which is not supported.")
            }
        }
        .filter { it.name.endsWith(".mps") || it.name == ".model" }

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
