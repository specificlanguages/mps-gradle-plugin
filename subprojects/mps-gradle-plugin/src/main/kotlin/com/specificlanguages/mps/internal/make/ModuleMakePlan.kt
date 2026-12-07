package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.internal.worker.protocol.GeneratorOptions
import com.specificlanguages.mps.modelparser.ModelXmlParser
import com.specificlanguages.mps.modelparser.ModuleDescriptor
import com.specificlanguages.mps.modelparser.build.BuildProject
import com.specificlanguages.mps.modelparser.build.BuildProjects
import org.gradle.api.GradleException
import java.io.File

/** What planning module makes needs to know about a main build. */
internal class PlannedBuild(val name: String, val buildSolutionDescriptor: File, val buildFile: File)

/** A module make to register: a module cycle and how to make it. */
internal class PlannedMake(val cycle: ModuleCycle, val generatorOptions: GeneratorOptions, val javaLevel: String?)

/**
 * Plans the module makes of the modules that the main [builds] list, from the build projects in the models of their
 * build solutions and from [graph]. [buildSolutions] are the descriptors of the build solutions of all builds, which
 * get no module makes. Files are read through [read]; folder macros of the build projects take their values from
 * [pathVariables], or else from their default paths.
 */
internal fun planModuleMakes(
    builds: List<PlannedBuild>,
    buildSolutions: Collection<File>,
    graph: ModuleGraph,
    pathVariables: Map<String, File>,
    read: FileReader,
): List<PlannedMake> {
    val buildProjects = builds.sortedBy { it.name }.associate { it.name to buildProject(it, graph, pathVariables, read) }
    val modulesByBuild = buildProjects.mapValues { (buildName, buildProject) ->
        buildProject.modules().map { module ->
            graph.module(module.descriptor().toFile()) ?: throw GradleException(
                "Module ${module.name()} of build $buildName (${module.descriptor()}) is not a module of the MPS " +
                        "project: .mps/modules.xml doesn't list it."
            )
        }
    }
    val buildSolutionIds = buildSolutions.mapNotNull(graph::module).map(ModuleDescriptor::id).toSet()
    return planModuleCycles(modulesByBuild, graph.modules, buildSolutionIds).map { cycle ->
        val buildProject = buildProjects.getValue(cycle.buildName)
        val options = buildProject.generatorOptions().map {
            GeneratorOptions(it.strict(), it.parallelThreads(), it.inplace(), it.hideWarnings(), it.createStaticRefs())
        }
        PlannedMake(cycle, options.orElse(GeneratorOptions.DEFAULTS), buildProject.javaLevel().orElse(null))
    }
}

/** The build project in the models of the build solution of [build] that generates the build's `buildFile`. */
private fun buildProject(
    build: PlannedBuild,
    graph: ModuleGraph,
    pathVariables: Map<String, File>,
    read: FileReader,
): BuildProject {
    val buildSolution = graph.module(build.buildSolutionDescriptor)
        ?: throw GradleException("Build solution of build ${build.name} not found: ${build.buildSolutionDescriptor}")
    val macros = pathVariables.mapValues { it.value.toPath() }
    val buildProjects = buildSolution.modelRootDirectories().flatMap { modelFiles(it.toFile()) }.distinct()
        .flatMap { modelFile ->
            val content = read(modelFile) ?: return@flatMap emptyList()
            val model = ModelXmlParser.parse(content, modelFile.path)
            BuildProjects.read(model, modelFile.path, buildSolution.moduleDirectory(), macros)
        }
    val buildFile = build.buildFile.canonicalFile
    return buildProjects.firstOrNull { it.buildFile().toFile().canonicalFile == buildFile }
        ?: throw GradleException(
            "None of the build projects in the models of ${build.buildSolutionDescriptor} generates $buildFile, the " +
                    "buildFile of build ${build.name}. Build projects found: " +
                    buildProjects.joinToString { "${it.name()} (${it.buildFile()})" }.ifEmpty { "none" }
        )
}

/**
 * The model files in [directory]. Lists directories with `File.listFiles`, which the configuration cache records as
 * an input.
 */
private fun modelFiles(directory: File): List<File> {
    val result = mutableListOf<File>()
    for (child in directory.listFiles().orEmpty().sortedBy { it.name }) {
        when {
            child.isDirectory && child.resolve(".model").isFile -> throw GradleException(
                "$child is a model in file-per-root persistence, which is not supported for build models."
            )
            child.isDirectory -> result += modelFiles(child)
            child.name.endsWith(".mpb") -> throw GradleException(
                "$child is a model in binary persistence, which is not supported for build models."
            )
            child.name.endsWith(".mps") -> result += child
        }
    }
    return result
}
