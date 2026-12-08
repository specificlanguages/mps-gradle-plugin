package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.internal.worker.protocol.GeneratorOptions
import com.specificlanguages.mps.modelparser.ModelXmlParser
import com.specificlanguages.mps.modelparser.ModuleDescriptor
import com.specificlanguages.mps.modelparser.build.BuildProject
import com.specificlanguages.mps.modelparser.build.BuildProjects
import java.io.File
import org.gradle.api.GradleException

/** What planning make tasks needs to know about a build. */
internal class PlannedBuild(val name: String, val buildSolutionDescriptor: File, val buildFile: File)

/** A module cycle make task to register: the cycle and how to make it. */
internal class PlannedModuleCycleMakeTask(
    val cycle: ModuleCycle,
    val generatorOptions: GeneratorOptions,
    val javaLevel: String?,
)

/**
 * Plans the module cycle make tasks of the modules that the [builds] list, from the build projects in the models of
 * their build solutions and from [graph]. [buildSolutions] are the descriptors of the build solutions of all builds,
 * which belong to no module cycle. Files are read through [read]; folder macros of the build projects take their values
 * from [pathVariables], or else from their default paths.
 */
internal fun planModuleCycleMakeTasks(
    builds: List<PlannedBuild>,
    buildSolutions: Collection<File>,
    graph: ModuleGraph,
    pathVariables: Map<String, File>,
    read: FileReader,
): List<PlannedModuleCycleMakeTask> {
    val buildProjects =
        builds.sortedBy { it.name }.associate { it.name to buildProject(it, graph, pathVariables, read) }
    val modulesByBuild = buildProjects.mapValues { (buildName, buildProject) ->
        buildProject.modules().map { module ->
            graph.module(module.descriptor().toFile())
                ?: throw GradleException(
                    "Module ${module.name()} of build $buildName (${module.descriptor()}) is not a module of the MPS " +
                        "project: .mps/modules.xml doesn't list it."
                )
        }
    }
    val buildSolutionIds = graph.modulesOf(buildSolutions).map(ModuleDescriptor::id).toSet()
    return planModuleCycles(modulesByBuild, graph.modules, buildSolutionIds).map { cycle ->
        val buildProject = buildProjects.getValue(cycle.buildName)
        val options =
            buildProject.generatorOptions()?.let {
                GeneratorOptions(
                    it.strict(),
                    it.parallelThreads(),
                    it.inplace(),
                    it.hideWarnings(),
                    it.createStaticRefs(),
                )
            }
        PlannedModuleCycleMakeTask(cycle, options ?: GeneratorOptions.DEFAULTS, buildProject.javaLevel())
    }
}

/** The build project in the models of the build solution of [build] that generates the build's `buildFile`. */
private fun buildProject(
    build: PlannedBuild,
    graph: ModuleGraph,
    pathVariables: Map<String, File>,
    read: FileReader,
): BuildProject {
    val buildSolution =
        graph.module(build.buildSolutionDescriptor)
            ?: throw GradleException(
                "Build solution of build ${build.name} not found: ${build.buildSolutionDescriptor}"
            )
    val buildProjects = buildProjectsOf(buildSolution, pathVariables, read)
    val buildFile = build.buildFile.canonicalFile
    return buildProjects.firstOrNull { it.buildFile().toFile().canonicalFile == buildFile }
        ?: throw GradleException(
            "None of the build projects in the models of ${build.buildSolutionDescriptor} generates $buildFile, the " +
                "buildFile of build ${build.name}. Build projects found: " +
                buildProjects.joinToString { "${it.name()} (${it.buildFile()})" }.ifEmpty { "none" }
        )
}

/**
 * The build solution make task to register: makes [buildSolutions], loading [dependencies], and writes
 * [antBuildScripts]. [buildModuleDescriptors] are the descriptors of the modules that the build projects list.
 */
internal class PlannedBuildSolutionMakeTask(
    val buildSolutions: List<ModuleDescriptor>,
    val dependencies: List<ModuleDescriptor>,
    val antBuildScripts: List<File>,
    val buildModuleDescriptors: List<File>,
)

/**
 * Plans the build solution make task, which makes [buildSolutions], the descriptors of the build solutions of all
 * builds, from the build projects in their models and from [graph]. Build solutions that [graph] doesn't know are left
 * out. Files are read through [read]; folder macros of the build projects take their values from [pathVariables], or
 * else from their default paths.
 */
internal fun planBuildSolutionMakeTask(
    buildSolutions: Collection<File>,
    graph: ModuleGraph,
    pathVariables: Map<String, File>,
    read: FileReader,
): PlannedBuildSolutionMakeTask {
    val modules = graph.modulesOf(buildSolutions)
    val buildProjects = modules.flatMap { buildProjectsOf(it, pathVariables, read) }
    return PlannedBuildSolutionMakeTask(
        buildSolutions = modules,
        dependencies = graph.modulesOf(graph.dependencies(modules.map { it.file().toFile() })),
        antBuildScripts = buildProjects.map { it.buildFile().toFile() }.distinct(),
        buildModuleDescriptors = buildProjects.flatMap { it.modules() }.map { it.descriptor().toFile() }.distinct(),
    )
}

/** The build projects in the models of [buildSolution]. */
private fun buildProjectsOf(
    buildSolution: ModuleDescriptor,
    pathVariables: Map<String, File>,
    read: FileReader,
): List<BuildProject> {
    val macros = pathVariables.mapValues { it.value.toPath() }
    return buildSolution
        .modelRootDirectories()
        .flatMap { modelFiles(it.toFile()) }
        .distinct()
        .flatMap { modelFile ->
            val content = read(modelFile) ?: return@flatMap emptyList()
            val model = ModelXmlParser.parse(content, modelFile.path)
            BuildProjects.read(model, modelFile.path, buildSolution.moduleDirectory(), macros)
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
