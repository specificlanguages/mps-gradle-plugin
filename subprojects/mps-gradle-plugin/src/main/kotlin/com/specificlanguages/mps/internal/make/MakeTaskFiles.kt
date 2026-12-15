package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.MakeTask
import com.specificlanguages.mps.modelparser.DevKit
import com.specificlanguages.mps.modelparser.ModelModule
import com.specificlanguages.mps.modelparser.ModuleDescriptor
import com.specificlanguages.mps.modelparser.ModuleId
import java.io.File

/**
 * The files that a make task reads and writes, as far as they follow from the module descriptors: the part of its cache
 * key that comes from the modules, and the outputs it caches. The make task declares each property as the [MakeTask]
 * property of the same name, whose annotation sets its path sensitivity.
 */
internal data class MakeTaskFiles(
    /**
     * Descriptors of the modules that the task loads, including those that it makes, and of the languages of any
     * generators among them.
     */
    val modulesToLoad: List<File>,
    /** Source files of the modules to make, one entry per module. */
    val moduleSources: List<ModuleSourceFiles>,
    /** Source files of the modules that the task loads without making them, one entry per module. */
    val dependencySources: List<ModuleSourceFiles>,
    /** The directories that MPS writes for the modules that the task loads without making them, read by the task. */
    val dependencyOutputs: List<File>,
    /** The directories that the task writes, in the order of the modules to make. */
    val outputDirectories: List<File>,
    /** Build solution make task only: descriptors of the listed modules of the build projects, which MPS reads. */
    val listedModuleDescriptors: List<File> = emptyList(),
    /** Build solution make task only: the Ant build scripts it writes. */
    val antBuildScripts: List<File> = emptyList(),
)

/**
 * The source files of a module: the model roots and the Java libraries, each a directory taken whole or a jar. Other
 * files in the module directory, such as icons, are not part of them.
 */
internal data class ModuleSourceFiles(
    /** The ID of the module, which identifies its source files among those of other make tasks. */
    val moduleId: ModuleId,
    val locations: List<File>,
)

/**
 * Decides the files of the make task that makes [modules] and loads [modulesToLoad], resolving output directories with
 * [outputs]. A generator is loaded and made through the descriptor of its language.
 */
internal fun makeTaskFiles(
    modules: Collection<ModuleDescriptor>,
    modulesToLoad: Collection<ModuleDescriptor>,
    outputs: OutputDirectories = OutputDirectories.STANDARD,
): MakeTaskFiles {
    val loaded = modulesToLoad.distinct().filter { it !in modules }
    return MakeTaskFiles(
        modulesToLoad = (modules + loaded).map { it.file().toFile() }.distinct(),
        moduleSources = modules.map(::sourcesOf),
        dependencySources = loaded.map(::sourcesOf),
        dependencyOutputs = outputs.of(loaded),
        outputDirectories = outputs.of(modules),
    )
}

/** The source files of [module]. */
internal fun sourcesOf(module: ModuleDescriptor): ModuleSourceFiles =
    ModuleSourceFiles(
        module.id(),
        when (module) {
            is DevKit -> emptyList()
            is ModelModule -> module.modelRootsAndLibraries().map { it.toFile() }.distinct()
        },
    )
