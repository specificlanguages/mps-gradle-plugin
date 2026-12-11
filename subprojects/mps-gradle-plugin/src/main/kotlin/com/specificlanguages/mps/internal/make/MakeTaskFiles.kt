package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.MakeTask
import com.specificlanguages.mps.modelparser.ModuleDescriptor
import java.io.File

/**
 * The files that a make task reads and writes, as far as they follow from the module descriptors: the part of its cache
 * key that comes from the modules, and the outputs it caches. The make task declares each property as the [MakeTask]
 * property of the same name, whose annotation sets its path sensitivity.
 */
internal data class MakeTaskFiles(
    /** Descriptors of the modules to make, and of the languages of the generators to make. */
    val moduleDescriptors: List<File>,
    /** Source files of the modules and generators to make, one entry per module or generator. */
    val moduleSources: List<ModuleSourceFiles>,
    /**
     * Descriptors of the modules that the task loads without making them, and of the languages of the generators that
     * it loads without making them, other than [moduleDescriptors].
     */
    val dependencyDescriptors: List<File>,
    /** Source files of the modules and generators that the task loads, one entry per module or generator. */
    val dependencySources: List<ModuleSourceFiles>,
    /** The directories that MPS writes for the modules and generators that the task loads, read by the task. */
    val dependencyOutputs: List<File>,
    /** The directories that the task writes, in the order of the modules and generators to make. */
    val outputDirectories: List<File>,
    /** Build solution make task only: descriptors of the modules that the build projects list, which MPS reads. */
    val buildModuleDescriptors: List<File> = emptyList(),
    /** Build solution make task only: the Ant build scripts it writes. */
    val antBuildScripts: List<File> = emptyList(),
)

/**
 * The source files of a module or a generator: the model roots and the Java libraries, each a directory taken whole or
 * a jar. Other files in the module directory, such as icons, are not part of them.
 */
internal data class ModuleSourceFiles(
    /** The ID of the module or generator, which identifies its source files among those of other make tasks. */
    val moduleId: String,
    val locations: List<File>,
)

/**
 * Decides the files of the make task that makes [modules] and loads [modulesToLoad], both modules and generators. A
 * generator is loaded and made through the descriptor of its language.
 */
internal fun makeTaskFiles(
    modules: Collection<ModuleDescriptor>,
    modulesToLoad: Collection<ModuleDescriptor>,
): MakeTaskFiles {
    val descriptors = modules.map { it.file().toFile() }.distinct()
    val loaded = modulesToLoad.distinct().filter { it !in modules }
    return MakeTaskFiles(
        moduleDescriptors = descriptors,
        moduleSources = modules.map(::ownSourcesOf),
        dependencyDescriptors = loaded.map { it.file().toFile() }.distinct().filter { it !in descriptors },
        dependencySources = loaded.map(::ownSourcesOf),
        dependencyOutputs = outputDirectoriesOf(loaded),
        outputDirectories = outputDirectoriesOf(modules),
    )
}

/** The source files of [module] and its generators. */
internal fun sourcesOf(module: ModuleDescriptor): ModuleSourceFiles =
    ModuleSourceFiles(
        module.id(),
        module.allModules().flatMap { it.modelRootsAndLibraries() }.map { it.toFile() }.distinct(),
    )

/** The source files of [module], a module or a generator, without those of the generators of a language. */
private fun ownSourcesOf(module: ModuleDescriptor): ModuleSourceFiles =
    ModuleSourceFiles(module.id(), module.modelRootsAndLibraries().map { it.toFile() }.distinct())
