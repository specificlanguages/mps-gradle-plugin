package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.deps.ModuleId
import java.io.File
import java.nio.file.Path

/**
 * Inputs and outputs for the build solution make task (`generateBuildScripts`), together with the `buildSolutions`
 * variant exports.
 */
internal class BuildSolutions(
    val files: MakeTaskFiles,
    /** The IDs of the build solutions to make. */
    val moduleIds: List<ModuleId>,
    /** Sorted IDs of external modules in the generation closure of the build solutions. */
    val externalModuleIds: List<ModuleId>,
    private val graph: ModuleGraph,
    private val pathVariables: Map<String, Path>,
    /** Normalized relative paths of extra output directories for the build solutions, keyed by module ID. */
    val extraOutputPathsByModule: Map<ModuleId, List<String>>,
    /** Extra output directories resolved for the build solutions, for cleaning. */
    val extraOutputDirectories: List<File>,
) {
    /**
     * The files exported for other Gradle projects to load the build solutions [published] as source modules: the
     * descriptors of [published] and their runtime closure, together with their source files.
     */
    fun exports(published: Collection<File>): List<File> {
        val descriptors = published.distinct()
        val publishedModules = graph.modulesOf(descriptors)
        val closure = graph.runtimeClosure(publishedModules)
        return buildList {
            addAll(descriptors)
            addAll(closure.files)
            addAll((publishedModules + closure.modules).flatMap { sourcesOf(it, pathVariables).locations }.distinct())
        }
    }
}
