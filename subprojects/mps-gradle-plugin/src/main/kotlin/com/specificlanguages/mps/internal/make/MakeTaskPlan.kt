package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.MpsBuild
import com.specificlanguages.mps.internal.worker.protocol.GeneratorOptions
import com.specificlanguages.mps.modelparser.ModelXmlParser
import com.specificlanguages.mps.modelparser.ModuleDescriptor
import com.specificlanguages.mps.modelparser.build.BuildProject
import com.specificlanguages.mps.modelparser.build.BuildProjects
import java.io.File
import org.gradle.api.GradleException

/**
 * An **MPS build** with the values of its properties that planning the make tasks uses: its name, build solution
 * descriptor and `buildFile`.
 */
internal class ResolvedMpsBuild(val name: String, val buildSolutionDescriptor: File, val buildFile: File)

/** The **MPS builds** [mpsBuilds] with the values of their properties. Fails if a property has no value. */
internal fun resolvedMpsBuilds(mpsBuilds: Collection<MpsBuild>): List<ResolvedMpsBuild> = mpsBuilds.map { build ->
    ResolvedMpsBuild(build.name, build.buildSolutionDescriptor.get().asFile, build.buildFile.get().asFile)
}

/**
 * The **MPS build projects** in the models of build solutions. The models of each build solution are read through
 * [read] and parsed once. Folder macros of the MPS build projects take their values from [pathVariables], or else from
 * their default paths. The module graph reads module descriptors through [read] as well, so that the build projects and
 * the graph share one reader.
 */
internal class MpsBuildProjects(private val pathVariables: () -> Map<String, File>, val read: FileReader) {
    private val buildProjects = mutableMapOf<File, List<BuildProject>>()

    /** The MPS build projects in the models of [buildSolution]. */
    fun of(buildSolution: ModuleDescriptor): List<BuildProject> =
        buildProjects.getOrPut(buildSolution.file().toFile().canonicalFile) { readBuildProjects(buildSolution) }

    private fun readBuildProjects(buildSolution: ModuleDescriptor): List<BuildProject> {
        val macros = pathVariables().mapValues { it.value.toPath() }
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
}

/**
 * The module graph of the **own modules** of a Gradle project: the build solutions with the descriptor files
 * [buildSolutions], and the modules listed in the MPS build projects of [builds], the **listed modules**. No modules
 * are taken from an MPS build whose build solution doesn't exist or has no MPS build project that generates the
 * `buildFile` of the MPS build; planning the make tasks fails for such an MPS build.
 */
internal fun readModuleGraph(
    buildSolutions: Collection<File>,
    builds: List<ResolvedMpsBuild>,
    mpsBuildProjects: MpsBuildProjects,
): ModuleGraph {
    val buildSolutionGraph = ModuleGraph.read(buildSolutions, mpsBuildProjects.read)
    val listedModules =
        builds
            .flatMap { build ->
                mpsBuildProjects.buildProjectOrNull(build, buildSolutionGraph)?.modules().orEmpty().map {
                    it.descriptor().toFile()
                }
            }
            .filter { buildSolutionGraph.module(it) == null }
    return ModuleGraph(buildSolutionGraph.modules + ModuleGraph.read(listedModules, mpsBuildProjects.read).modules)
}

/** A module cycle make task to register: the cycle and how to make it. */
internal class PlannedModuleCycleMakeTask(
    val cycle: ModuleCycle,
    val generatorOptions: GeneratorOptions,
    val javaLevel: String?,
)

/**
 * Plans the module cycle make tasks of the modules that the MPS build projects of [builds] list, from those MPS build
 * projects and from [graph]. [buildSolutions] are the descriptors of the build solutions of all MPS builds, which
 * belong to no module cycle. The MPS build projects come from [mpsBuildProjects].
 */
internal fun planModuleCycleMakeTasks(
    builds: List<ResolvedMpsBuild>,
    buildSolutions: Collection<File>,
    graph: ModuleGraph,
    mpsBuildProjects: MpsBuildProjects,
): List<PlannedModuleCycleMakeTask> {
    val buildProjects = builds.sortedBy { it.name }.associate { it.name to buildProject(it, graph, mpsBuildProjects) }
    val modulesByBuild = buildProjects.mapValues { (buildName, buildProject) ->
        buildProject.modules().map { module ->
            graph.module(module.descriptor().toFile())
                ?: throw GradleException(
                    "Module ${module.name()} of build $buildName not found: ${module.descriptor()} doesn't exist."
                )
        }
    }
    val buildSolutionIds = graph.modulesOf(buildSolutions).map(ModuleDescriptor::id).toSet()
    return planModuleCycles(graph, modulesByBuild, buildSolutionIds).map { cycle ->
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

/**
 * The MPS build project in the models of the build solution of [build] that generates the `buildFile` of [build]. Fails
 * if [graph] doesn't have the build solution or none of its MPS build projects generates that file.
 */
private fun buildProject(
    build: ResolvedMpsBuild,
    graph: ModuleGraph,
    mpsBuildProjects: MpsBuildProjects,
): BuildProject {
    mpsBuildProjects.buildProjectOrNull(build, graph)?.let {
        return it
    }
    val buildSolution =
        graph.module(build.buildSolutionDescriptor)
            ?: throw GradleException(
                "Build solution of build ${build.name} not found: ${build.buildSolutionDescriptor}"
            )
    throw GradleException(
        "None of the MPS build projects in the models of ${build.buildSolutionDescriptor} generates " +
            "${build.buildFile.canonicalFile}, the buildFile of MPS build ${build.name}. MPS build projects found: " +
            mpsBuildProjects.of(buildSolution).joinToString { "${it.name()} (${it.buildFile()})" }.ifEmpty { "none" }
    )
}

/**
 * The MPS build project in the models of the build solution of [build] that generates the `buildFile` of [build], or
 * null if [graph] doesn't have the build solution or none of its MPS build projects generates that file.
 */
private fun MpsBuildProjects.buildProjectOrNull(build: ResolvedMpsBuild, graph: ModuleGraph): BuildProject? =
    graph.module(build.buildSolutionDescriptor)?.let { of(it).generating(build.buildFile) }

/**
 * The build solution make task to register: makes [buildSolutions], loading [dependencies], the modules that generating
 * them needs, and writes [antBuildScripts]. [buildModuleDescriptors] are the descriptors of the modules that the build
 * projects list.
 */
internal class PlannedBuildSolutionMakeTask(
    val buildSolutions: List<ModuleDescriptor>,
    val dependencies: List<ModuleDescriptor>,
    val antBuildScripts: List<File>,
    val buildModuleDescriptors: List<File>,
)

/**
 * Plans the build solution make task, which makes [buildSolutions], the descriptors of the build solutions of all MPS
 * builds, from the MPS build projects in their models and from [graph]. Build solutions that [graph] doesn't have are
 * left out. The MPS build projects come from [mpsBuildProjects].
 */
internal fun planBuildSolutionMakeTask(
    buildSolutions: Collection<File>,
    graph: ModuleGraph,
    mpsBuildProjects: MpsBuildProjects,
): PlannedBuildSolutionMakeTask {
    val modules = graph.modulesOf(buildSolutions)
    val buildProjects = modules.flatMap(mpsBuildProjects::of)
    return PlannedBuildSolutionMakeTask(
        buildSolutions = modules,
        dependencies = graph.generationClosure(modules).modules,
        antBuildScripts = buildProjects.map { it.buildFile().toFile() }.distinct(),
        buildModuleDescriptors = buildProjects.flatMap { it.modules() }.map { it.descriptor().toFile() }.distinct(),
    )
}

/** The MPS build project of these that generates [buildFile], if any. */
private fun List<BuildProject>.generating(buildFile: File): BuildProject? = firstOrNull {
    it.buildFile().toFile().canonicalFile == buildFile.canonicalFile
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
