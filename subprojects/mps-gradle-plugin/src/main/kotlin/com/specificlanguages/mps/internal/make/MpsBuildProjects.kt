package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.modelparser.DevKit
import com.specificlanguages.mps.modelparser.ModelModule
import com.specificlanguages.mps.modelparser.ModelXmlParser
import com.specificlanguages.mps.modelparser.ModuleDescriptor
import com.specificlanguages.mps.modelparser.Solution
import com.specificlanguages.mps.modelparser.build.BuildProject
import com.specificlanguages.mps.modelparser.build.BuildProjects
import java.io.File
import org.gradle.api.GradleException

/**
 * The **MPS build projects** in the models of build solutions. The models of each build solution are read through
 * [read] and parsed once.
 */
internal class MpsBuildProjects(
    private val read: FileReader,
    private val moduleReader: ModuleReader = ModuleReader(read, readModelLanguageImportsFromDisk),
) {
    private val buildProjects = mutableMapOf<File, List<BuildProject>>()

    /**
     * The MPS build projects in the models of the build solution described by [buildSolutionDescriptor]. Fails if the
     * file cannot be read or is not a solution descriptor.
     */
    fun of(buildSolutionDescriptor: File): List<BuildProject> {
        val modules = moduleReader.modules(listOf(buildSolutionDescriptor))
        if (modules.isEmpty()) {
            throw GradleException("Build solution descriptor $buildSolutionDescriptor could not be read.")
        }
        val solution =
            modules.singleOrNull() as? Solution
                ?: throw GradleException("$buildSolutionDescriptor is not a solution descriptor.")
        return of(solution)
    }

    /** The MPS build projects in the models of [buildSolution]. */
    fun of(buildSolution: ModuleDescriptor): List<BuildProject> =
        buildProjects.getOrPut(buildSolution.file().toFile().canonicalFile) { readBuildProjects(buildSolution) }

    private fun readBuildProjects(buildSolution: ModuleDescriptor): List<BuildProject> {
        val modelRoots =
            when (buildSolution) {
                is DevKit -> return emptyList()
                is ModelModule -> buildSolution.defaultModelRootDirectories()
            }
        return modelRoots
            .flatMap { modelFiles(it.toFile()) }
            .onEach {
                if (it.name == ".model") {
                    throw GradleException(
                        "${it.parentFile} is a model in file-per-root persistence, which is not supported for build " +
                            "models."
                    )
                }
            }
            .distinct()
            .flatMap { modelFile ->
                val content = read(modelFile) ?: return@flatMap emptyList()
                val model = ModelXmlParser.parse(content, modelFile.path)
                BuildProjects.read(model, modelFile.path, buildSolution.moduleDirectory())
            }
    }

    /**
     * The MPS build project in the models of the build solution of [build] whose Ant build script is the
     * [antBuildScript][ResolvedMpsBuild.antBuildScript] of [build], or null if [build] has no `antBuildScript`, [graph]
     * doesn't have the build solution, or no MPS build project of the build solution has that Ant build script.
     */
    fun buildProjectOrNull(build: ResolvedMpsBuild, graph: ModuleGraph): BuildProject? {
        val antBuildScript = build.antBuildScript?.canonicalFile
        val buildSolution = graph.module(build.buildSolutionDescriptor)
        if (antBuildScript == null || buildSolution == null) return null
        return of(buildSolution).firstOrNull { it.antBuildScript().toFile().canonicalFile == antBuildScript }
    }

    /**
     * The MPS build project in the models of the build solution of [build] whose Ant build script is the
     * [antBuildScript][ResolvedMpsBuild.antBuildScript] of [build]. Fails if [build] has no `antBuildScript`, [graph]
     * doesn't have the build solution, or no MPS build project of the build solution has that Ant build script.
     */
    fun buildProject(build: ResolvedMpsBuild, graph: ModuleGraph): BuildProject {
        buildProjectOrNull(build, graph)?.let {
            return it
        }
        val buildSolution = graph.module(build.buildSolutionDescriptor)
        val message =
            when {
                build.antBuildScript == null ->
                    "MPS build ${build.name} has no antBuildScript, which is needed to make its modules separately."
                buildSolution == null ->
                    "Build solution of MPS build ${build.name} not found: ${build.buildSolutionDescriptor}"
                else -> {
                    val found = of(buildSolution).joinToString { "${it.name()} (${it.antBuildScript()})" }
                    "No MPS build project in the models of ${build.buildSolutionDescriptor} has " +
                        "${build.antBuildScript.canonicalFile}, the antBuildScript of MPS build ${build.name}, as its " +
                        "Ant build script. MPS build projects found: ${found.ifEmpty { "none" }}"
                }
            }
        throw GradleException(message)
    }
}
