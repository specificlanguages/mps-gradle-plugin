package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.MakeTask
import com.specificlanguages.mps.modelparser.ModuleDescriptor
import java.io.File

/**
 * The files that a make task reads and writes, as far as they follow from the module descriptors: the part of its cache
 * key that comes from the modules, and the outputs it caches. [makeTaskFiles] decides them; the make task declares each
 * property as the [MakeTask] property of the same name, whose annotation sets its path sensitivity. The build solution
 * make task is the exception: the plugin declares its descriptors, modules to load and output directories from the
 * builds, in every project, so that it gets them also without `makeModulesSeparately()`.
 */
internal data class MakeTaskFiles(
    /** Descriptors of the modules to make. */
    val moduleDescriptors: List<File>,
    /** Source files of the modules to make, one entry per module. */
    val moduleSources: List<ModuleSourceFiles>,
    /** Descriptors of the modules that the task loads without making them. */
    val modulesToLoad: List<File>,
    /** Source files of [modulesToLoad], one entry per module. */
    val dependencySources: List<ModuleSourceFiles>,
    /** The directories that MPS writes for [modulesToLoad], read by the task. */
    val dependencyOutputs: List<File>,
    /** The directories that the task writes, in the order of the modules to make. */
    val outputDirectories: List<File>,
    /** Build solution make task only: descriptors of the modules that the build projects list, which MPS reads. */
    val buildModuleDescriptors: List<File> = emptyList(),
    /** Build solution make task only: the Ant build scripts it writes. */
    val antBuildScripts: List<File> = emptyList(),
)

/**
 * The source files of a module and its generators: the model roots and the Java libraries, without the directories that
 * MPS writes. Other files in the module directory, such as icons, are not part of them.
 */
internal data class ModuleSourceFiles(
    /** The ID of the module, which identifies its source files among those of other make tasks. */
    val moduleId: String,
    val locations: List<SourceLocation>,
)

/** A model root or Java library of a module. */
internal sealed interface SourceLocation {
    val file: File
}

/** A jar, taken as one file. */
internal data class SourceJar(override val file: File) : SourceLocation

/** A directory, taken with all files in it except those under [excludes] (paths relative to [file], with `/`). */
internal data class SourceDirectory(override val file: File, val excludes: List<String>) : SourceLocation

/** The files of the module cycle make task [makeTask]; see [makeTaskFiles]. */
internal fun makeTaskFiles(makeTask: PlannedModuleCycleMakeTask, context: MakeTaskContext): MakeTaskFiles =
    makeTaskFiles(makeTask.cycle.modules, makeTask.cycle.dependencies, context)

/**
 * The files of the build solution make task [makeTask]; see [makeTaskFiles]. Unlike a module cycle make task, it
 * doesn't read the outputs of the modules that it loads, and it writes the Ant build scripts besides directories.
 */
internal fun makeTaskFiles(makeTask: PlannedBuildSolutionMakeTask, context: MakeTaskContext): MakeTaskFiles =
    makeTaskFiles(makeTask.buildSolutions, makeTask.dependencies, context)
        .copy(
            dependencyOutputs = emptyList(),
            buildModuleDescriptors = makeTask.buildModuleDescriptors,
            antBuildScripts = makeTask.antBuildScripts,
        )

/** Decides the files of the make task that makes [modules] and loads [modulesToLoad]. */
internal fun makeTaskFiles(
    modules: Collection<ModuleDescriptor>,
    modulesToLoad: Collection<ModuleDescriptor>,
    context: MakeTaskContext,
): MakeTaskFiles {
    val loaded = modulesToLoad.distinct()
    return MakeTaskFiles(
        moduleDescriptors = modules.map { it.file().toFile() },
        moduleSources = modules.map(context::sourcesOf),
        modulesToLoad = loaded.map { it.file().toFile() },
        dependencySources = loaded.map(context::sourcesOf),
        dependencyOutputs = outputDirectoriesOf(loaded),
        outputDirectories = outputDirectoriesOf(modules),
    )
}

/**
 * What the files of a make task depend on besides its own modules: the directories that MPS writes for [modules], the
 * modules that any make task of the project makes or loads. Those inside a model root are left out of the source files,
 * so that a make task doesn't read what another one writes. The source files of each module are decided once, since
 * they are the same in every make task.
 */
internal class MakeTaskContext(modules: Collection<ModuleDescriptor>) {
    private val generatedDirectories = outputDirectoriesOf(modules).toSet()
    private val sources = mutableMapOf<String, ModuleSourceFiles>()

    /** The source files of [module] and its generators. */
    fun sourcesOf(module: ModuleDescriptor): ModuleSourceFiles =
        sources.getOrPut(module.id()) {
            ModuleSourceFiles(
                module.id(),
                module
                    .allModules()
                    .flatMap { it.modelRootsAndLibraries() }
                    .map { location ->
                        if (location.fileName.toString().endsWith(".jar")) {
                            SourceJar(location.toFile())
                        } else {
                            val directory = location.toFile()
                            SourceDirectory(
                                directory,
                                generatedDirectories
                                    .filter { it != directory && it.startsWith(directory) }
                                    .map { it.relativeTo(directory).invariantSeparatorsPath + "/**" },
                            )
                        }
                    },
            )
        }
}
