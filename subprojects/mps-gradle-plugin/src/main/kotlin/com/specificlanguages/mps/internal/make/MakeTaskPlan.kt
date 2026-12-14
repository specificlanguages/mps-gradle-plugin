package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.MpsBuild
import com.specificlanguages.mps.internal.worker.protocol.GeneratorOptions
import com.specificlanguages.mps.modelparser.JavaCompile
import com.specificlanguages.mps.modelparser.ModuleDescriptor
import com.specificlanguages.mps.modelparser.ModuleId
import com.specificlanguages.mps.modelparser.ModuleKind
import com.specificlanguages.mps.modelparser.build.BuildGeneratorOptions
import com.specificlanguages.mps.modelparser.build.BuildProject
import java.io.File
import org.gradle.api.DomainObjectCollection
import org.gradle.api.GradleException
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.Provider
import org.gradle.api.provider.ProviderFactory

/** An **MPS build** with the values of its properties that planning the make tasks uses. */
internal class ResolvedMpsBuild(
    val name: String,
    val buildSolutionDescriptor: File,
    /** The `buildFile` of the MPS build, if set. Without it, the modules of the MPS build can't be planned. */
    val buildFile: File?,
)

/** The **MPS builds** [mpsBuilds] with the values of their properties. */
internal fun resolvedMpsBuilds(mpsBuilds: Collection<MpsBuild>): List<ResolvedMpsBuild> = mpsBuilds.map { build ->
    ResolvedMpsBuild(
        build.name,
        build.buildSolutionDescriptor.get().asFile,
        build.buildFile.orNull?.asFile,
    )
}

/**
 * The make tasks of a Gradle project, planned by [planMakeTasks]: the build solution make task, and the module cycle
 * make tasks of the modules that the MPS builds list.
 */
internal class MakeTaskPlan(
    /** The build solution make task, `generateBuildScripts`. */
    val buildSolutionPlan: BuildSolutionMakeTaskPlan,
    moduleCyclePlans: () -> List<ModuleCycleMakeTaskPlan>,
) {
    /**
     * The module cycle make tasks, dependencies first. Planned when first queried, because planning them fails on MPS
     * builds that Gradle projects without `makeModulesSeparately()` may have, such as one without a `buildFile`.
     */
    val moduleCyclePlans: List<ModuleCycleMakeTaskPlan> by lazy(moduleCyclePlans)
}

/**
 * The build solution make task: what it makes, loads, reads and writes ([files]), and the files that the Gradle project
 * exports ([exports]).
 */
internal class BuildSolutionMakeTaskPlan(
    /**
     * The files of the task. It makes the build solutions of all MPS builds, also those whose descriptor doesn't exist,
     * so that the task fails on them; loads the generation closure of the build solutions; doesn't read the outputs of
     * the modules it loads; and writes the Ant build scripts besides directories.
     */
    val files: MakeTaskFiles,
    private val graph: ModuleGraph,
) {
    /**
     * The files that the Gradle project exports for other Gradle projects to load the build solutions [published] as
     * source modules: the descriptors of [published] and of their runtime closure, with the source files of these
     * modules. The descriptors of build solutions that don't exist are exported too. [published] are the build solution
     * descriptors of the published main builds, which are read when the exports are queried.
     */
    fun exports(published: Collection<File>): List<File> {
        val descriptors = published.distinct()
        val publishedModules = graph.modulesOf(descriptors)
        val closure = graph.runtimeClosure(publishedModules)
        return descriptors +
            closure.files +
            graph.withGenerators(publishedModules + closure.modules).flatMap { sourcesOf(it).locations }.distinct()
    }
}

/** A module cycle make task: makes one module, or the modules of one module cycle. */
internal class ModuleCycleMakeTaskPlan(
    /** `make_<module>`, or `make_<first module>_cycle` for a module cycle, by module name. */
    val gradleTaskName: String,
    /** The name of the MPS build that lists the modules. */
    val mpsBuildName: String,
    /** The names of the modules to make, sorted. */
    val moduleNames: List<String>,
    val files: MakeTaskFiles,
    /** The generator options of the MPS build. */
    val generatorOptions: GeneratorOptions,
    /** The Java level of the MPS build, if it sets one. */
    val javaLevel: String?,
    /** The names of the module cycle make tasks that make modules that this one loads, which run before it. */
    val predecessors: List<String>,
    /** Whether the task loads a build solution, which the build solution make task makes and must run before it. */
    val runsAfterBuildSolutionMakeTask: Boolean,
    private val moduleDirectories: List<File>,
) {
    /** Whether [directory] is in the directory of a module that the task makes or loads. */
    fun hasModuleDirectoryContaining(directory: File): Boolean = moduleDirectories.any(directory::startsWith)
}

/**
 * Plans the make tasks of a Gradle project with the MPS builds [builds]. Build project macros take their values from
 * [pathVariables], or else from their default paths. Reads the build models and module descriptors through [read], each
 * file once, and the languages and devkits that the models of the modules use through [modelLanguageImports].
 *
 * Without a `buildFile`, an MPS build contributes only its build solution: no MPS build project of the build solution
 * can be matched to it.
 */
internal fun planMakeTasks(
    builds: List<ResolvedMpsBuild>,
    pathVariables: Map<String, File>,
    read: FileReader = readFromDisk,
    modelLanguageImports: ModelLanguageImportsReader = readModelLanguageImportsFromDisk,
): MakeTaskPlan {
    val mpsBuildProjects = MpsBuildProjects(pathVariables, read)
    val graph = readModuleGraph(builds, mpsBuildProjects, modelLanguageImports)
    val buildSolutions = graph.modulesOf(builds.map { it.buildSolutionDescriptor })
    return MakeTaskPlan(planBuildSolutionMakeTask(builds, buildSolutions, graph, mpsBuildProjects)) {
        planModuleCycleMakeTasks(builds, buildSolutions, graph, mpsBuildProjects)
    }
}

/**
 * The make task plan of the Gradle project with [mpsBuilds] (see [planMakeTasks]), made the first time it is queried.
 * Files and model language imports are read through Gradle providers, so that the configuration cache sees them.
 */
internal fun projectMakeTaskPlan(
    mpsBuilds: DomainObjectCollection<MpsBuild>,
    pathVariables: Provider<Map<String, File>>,
    providers: ProviderFactory,
    objects: ObjectFactory,
): Provider<MakeTaskPlan> {
    val plan by lazy {
        planMakeTasks(
            resolvedMpsBuilds(mpsBuilds),
            pathVariables.get(),
            gradleFileReader(providers, objects),
            gradleModelLanguageImportsReader(providers),
        )
    }
    return providers.provider { plan }
}

/**
 * The module graph of the **own modules** of a Gradle project: the build solutions of [builds], and the modules listed
 * in their MPS build projects, the **listed modules**. No modules are taken from an MPS build whose build solution
 * doesn't exist or has no MPS build project whose Ant build script is the `buildFile` of the MPS build; planning the
 * module cycle make tasks fails for such an MPS build.
 */
private fun readModuleGraph(
    builds: List<ResolvedMpsBuild>,
    mpsBuildProjects: MpsBuildProjects,
    modelLanguageImports: ModelLanguageImportsReader,
): ModuleGraph {
    val buildSolutionGraph = ModuleGraph.read(builds.map { it.buildSolutionDescriptor }, mpsBuildProjects.read)
    val listedModules =
        builds
            .flatMap { build ->
                mpsBuildProjects.buildProjectOrNull(build, buildSolutionGraph)?.modules().orEmpty().map {
                    it.descriptor().toFile()
                }
            }
            .filter { buildSolutionGraph.module(it) == null }
    val listedGraph = ModuleGraph.read(listedModules, mpsBuildProjects.read)
    val modules =
        buildSolutionGraph.withGenerators(buildSolutionGraph.modules) + listedGraph.withGenerators(listedGraph.modules)
    return ModuleGraph(modules, modelLanguageImports(modules))
}

/**
 * Plans the build solution make task, which makes [buildSolutions], the build solutions of [builds] that [graph] has.
 * Only the build models of MPS builds with a `buildFile` are read, as for the module graph.
 */
private fun planBuildSolutionMakeTask(
    builds: List<ResolvedMpsBuild>,
    buildSolutions: List<ModuleDescriptor>,
    graph: ModuleGraph,
    mpsBuildProjects: MpsBuildProjects,
): BuildSolutionMakeTaskPlan {
    val descriptors = builds.map { it.buildSolutionDescriptor }.distinct()
    val buildProjects =
        graph
            .modulesOf(builds.filter { it.buildFile != null }.map { it.buildSolutionDescriptor })
            .flatMap(mpsBuildProjects::of)
    val files =
        makeTaskFiles(buildSolutions, graph.withGenerators(graph.generationClosure(buildSolutions).modules))
            .copy(
                moduleDescriptors = descriptors,
                dependencyOutputs = emptyList(),
                buildModuleDescriptors =
                    buildProjects.flatMap { it.modules() }.map { it.descriptor().toFile() }.distinct(),
                antBuildScripts = buildProjects.map { it.buildFile().toFile() }.distinct(),
            )
    return BuildSolutionMakeTaskPlan(files, graph)
}

private fun planModuleCycleMakeTasks(
    builds: List<ResolvedMpsBuild>,
    buildSolutions: List<ModuleDescriptor>,
    graph: ModuleGraph,
    mpsBuildProjects: MpsBuildProjects,
): List<ModuleCycleMakeTaskPlan> {
    val buildProjects = builds.sortedBy { it.name }.associate { it.name to mpsBuildProjects.buildProject(it, graph) }
    val buildOf = mpsBuildsOfListedModules(buildProjects, graph)
    val buildSolutionIds = buildSolutions.map { it.id() }.toSet()
    val modulesById = graph.modules.associateBy { it.id() }
    val madeIds = buildOf.keys.filter { it !in buildSolutionIds && isMade(modulesById.getValue(it), graph) }.toSet()
    checkOutputsOutsideSources(graph, buildSolutions + madeIds.map(modulesById::getValue))

    val taskByModule = mutableMapOf<ModuleId, ModuleCycleMakeTaskPlan>()
    val result = mutableListOf<ModuleCycleMakeTaskPlan>()
    for (component in graph.stronglyConnectedComponents()) {
        val targets = component.filter(madeIds::contains).map(modulesById::getValue).sortedBy { it.name() }
        if (targets.isEmpty()) continue
        val buildNames = targets.map { buildOf.getValue(it.id()) }.toSet()
        if (buildNames.size > 1) {
            throw GradleException(
                "Modules ${targets.joinToString { it.name() }} depend on each other cyclically but belong to " +
                    "different MPS builds (${buildNames.joinToString()})."
            )
        }
        val buildName = buildNames.single()
        // Components come dependencies first, so the make tasks of the modules that this one is made after exist.
        // The generation closure needs nothing that MPS makes later: its modules are all reachable in the make order.
        val madeBefore = graph.reachableFrom(targets.map { it.id() }).map(modulesById::getValue)
        val loaded = (graph.generationClosure(targets).modules + madeBefore).distinct().filter { it !in targets }
        val predecessors =
            loaded
                .filter { it.id() in madeIds }
                .map { checkNotNull(taskByModule[it.id()]) { "${it.name()} is made after the modules that need it." } }
                .distinct()
        val buildProject = buildProjects.getValue(buildName)
        val plan =
            ModuleCycleMakeTaskPlan(
                gradleTaskName = makeTaskName(targets),
                mpsBuildName = buildName,
                moduleNames = targets.map { it.name() },
                files = makeTaskFiles(graph.withGenerators(targets), graph.withGenerators(loaded)),
                generatorOptions = buildProject.generatorOptions()?.toProtocol() ?: GeneratorOptions.DEFAULTS,
                javaLevel = buildProject.javaLevel(),
                predecessors = predecessors.map { it.gradleTaskName },
                runsAfterBuildSolutionMakeTask = loaded.any { it.id() in buildSolutionIds },
                moduleDirectories = (targets + loaded).map { it.moduleDirectory().toFile() },
            )
        result.add(plan)
        targets.forEach { taskByModule[it.id()] = plan }
    }
    return result
}

/**
 * The names of the MPS builds whose MPS build projects ([buildProjects], by MPS build name) list the modules of
 * [graph], by module ID. Fails if a listed module doesn't exist or two MPS builds list the same module.
 */
private fun mpsBuildsOfListedModules(
    buildProjects: Map<String, BuildProject>,
    graph: ModuleGraph,
): Map<ModuleId, String> {
    val buildOf = linkedMapOf<ModuleId, String>()
    for ((buildName, buildProject) in buildProjects) {
        for (listed in buildProject.modules()) {
            val module =
                graph.module(listed.descriptor().toFile())
                    ?: throw GradleException(
                        "Module ${listed.name()} of MPS build $buildName not found: ${listed.descriptor()} doesn't " +
                            "exist."
                    )
            val existing = buildOf.putIfAbsent(module.id(), buildName)
            if (existing != null && existing != buildName) {
                throw GradleException(
                    "Module ${module.name()} is part of MPS builds $existing and $buildName. A module can be made by " +
                        "one MPS build only."
                )
            }
        }
    }
    return buildOf
}

/** `make_<module>`, or `make_<first module>_cycle` for several [modules], sorted by name. */
private fun makeTaskName(modules: List<ModuleDescriptor>): String =
    if (modules.size == 1) "make_${modules[0].name()}" else "make_${modules[0].name()}_cycle"

/**
 * Whether a make task generates and compiles the module. Devkits, modules whose classes come from elsewhere (`ext`),
 * and modules without a facet that MPS generates into are only loaded.
 */
private fun isMade(module: ModuleDescriptor, graph: ModuleGraph) =
    module.kind() != ModuleKind.DEVKIT &&
        module.javaFacet()?.compile() != JavaCompile.EXT &&
        graph.withGenerators(listOf(module)).any { it.hasGenerationTarget() }

/**
 * Fails if MPS writes a directory for one of [made], the modules that make tasks make, inside a source location of one
 * of [modules], or at it. Make tasks read the source locations of the modules they make and load whole, so such a
 * directory would be read by make tasks that don't write it.
 */
private fun checkOutputsOutsideSources(graph: ModuleGraph, made: List<ModuleDescriptor>) {
    val outputs = made.flatMap { module ->
        outputDirectoriesOf(graph.withGenerators(listOf(module))).map { it.canonicalFile to module }
    }
    for (module in graph.modules) {
        for (location in graph.withGenerators(listOf(module)).flatMap { sourcesOf(it).locations }) {
            val canonicalLocation = location.canonicalFile
            val (output, writer) = outputs.firstOrNull { it.first.startsWith(canonicalLocation) } ?: continue
            throw GradleException(
                "$location, a model root or Java library of module ${module.name()}, contains $output, which MPS " +
                    "writes for module ${writer.name()}. Make tasks can't make modules whose sources contain " +
                    "generated files; move the model root or the output directory."
            )
        }
    }
}

private fun BuildGeneratorOptions.toProtocol() =
    GeneratorOptions(strict(), parallelThreads(), inplace(), hideWarnings(), createStaticRefs())
