package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.modelparser.ModelXmlParser
import com.specificlanguages.mps.modelparser.ModuleDescriptor
import com.specificlanguages.mps.modelparser.build.BuildProject
import com.specificlanguages.mps.modelparser.build.BuildProjects
import java.io.File
import org.gradle.api.GradleException

/**
 * The **MPS build projects** in the models of build solutions. The models of each build solution are read through
 * [read] and parsed once. Build project macros take their values from [pathVariables], or else from their default
 * paths.
 */
internal class MpsBuildProjects(private val pathVariables: Map<String, File>, val read: FileReader) {
    private val buildProjects = mutableMapOf<File, List<BuildProject>>()

    /** The MPS build projects in the models of [buildSolution]. */
    fun of(buildSolution: ModuleDescriptor): List<BuildProject> =
        buildProjects.getOrPut(buildSolution.file().toFile().canonicalFile) { readBuildProjects(buildSolution) }

    private fun readBuildProjects(buildSolution: ModuleDescriptor): List<BuildProject> {
        val macros = pathVariables.mapValues { it.value.toPath() }
        return buildSolution
            .defaultModelRootDirectories()
            .flatMap { modelFiles(it.toFile()) }
            .distinct()
            .flatMap { modelFile ->
                val content = read(modelFile) ?: return@flatMap emptyList()
                val model = ModelXmlParser.parse(content, modelFile.path)
                BuildProjects.read(model, modelFile.path, buildSolution.moduleDirectory(), macros)
            }
    }

    /**
     * The MPS build project in the models of the build solution of [build] whose Ant build script is the `buildFile` of
     * [build], or null if [build] has no `buildFile`, [graph] doesn't have the build solution, or no MPS build project
     * of the build solution has that Ant build script.
     */
    fun buildProjectOrNull(build: ResolvedMpsBuild, graph: ModuleGraph): BuildProject? {
        val buildFile = build.buildFile?.canonicalFile
        val buildSolution = graph.module(build.buildSolutionDescriptor)
        if (buildFile == null || buildSolution == null) return null
        return of(buildSolution).firstOrNull { it.buildFile().toFile().canonicalFile == buildFile }
    }

    /**
     * The MPS build project in the models of the build solution of [build] whose Ant build script is the `buildFile` of
     * [build]. Fails if [build] has no `buildFile`, [graph] doesn't have the build solution, or no MPS build project of
     * the build solution has that Ant build script.
     */
    fun buildProject(build: ResolvedMpsBuild, graph: ModuleGraph): BuildProject {
        buildProjectOrNull(build, graph)?.let {
            return it
        }
        val buildSolution = graph.module(build.buildSolutionDescriptor)
        val message =
            when {
                build.buildFile == null ->
                    "MPS build ${build.name} has no buildFile, which is needed to make its modules separately."
                buildSolution == null ->
                    "Build solution of MPS build ${build.name} not found: ${build.buildSolutionDescriptor}"
                else -> {
                    val found = of(buildSolution).joinToString { "${it.name()} (${it.buildFile()})" }
                    "No MPS build project in the models of ${build.buildSolutionDescriptor} has " +
                        "${build.buildFile.canonicalFile}, the buildFile of MPS build ${build.name}, as its Ant build " +
                        "script. MPS build projects found: ${found.ifEmpty { "none" }}"
                }
            }
        throw GradleException(message)
    }
}

/**
 * The model files in [directory]. Lists directories with `File.listFiles`, which the configuration cache records as an
 * input.
 */
private fun modelFiles(directory: File): List<File> {
    val result = mutableListOf<File>()
    for (child in directory.listFiles().orEmpty().sortedBy { it.name }) {
        when {
            child.isDirectory && child.resolve(".model").isFile ->
                throw GradleException(
                    "$child is a model in file-per-root persistence, which is not supported for build models."
                )
            child.isDirectory -> result += modelFiles(child)
            child.name.endsWith(".mpb") ->
                throw GradleException(
                    "$child is a model in binary persistence, which is not supported for build models."
                )
            child.name.endsWith(".mps") -> result += child
        }
    }
    return result
}
