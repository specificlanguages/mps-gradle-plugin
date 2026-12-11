package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.MpsBuild
import com.specificlanguages.mps.internal.worker.protocol.GeneratorOptions
import com.specificlanguages.mps.modelparser.JavaCompile
import com.specificlanguages.mps.modelparser.ModuleDescriptor
import com.specificlanguages.mps.modelparser.ModuleKind
import com.specificlanguages.mps.modelparser.build.BuildGeneratorOptions
import com.specificlanguages.mps.modelparser.build.BuildProject
import java.io.File
import org.gradle.api.DomainObjectCollection
import org.gradle.api.GradleException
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
    val buildSolutionMakeTask: BuildSolutionMakeTaskPlan,
    moduleCycleMakeTasks: () -> List<ModuleCycleMakeTaskPlan>,
) {
    /**
     * The module cycle make tasks, dependencies first. Planned when first queried, because planning them reads all
     * listed modules and fails on MPS builds that Gradle projects without `makeModulesSeparately()` may have, such as
     * one without a `buildFile`.
     */
    val moduleCycleMakeTasks: List<ModuleCycleMakeTaskPlan> by lazy(moduleCycleMakeTasks)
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
            (publishedModules + closure.modules).flatMap { sourcesOf(it).locations }.distinct()
    }
}

/**
 * A module cycle make task: makes one module or generator, or the modules and generators of one module cycle. A
 * language and its generators are made by separate make tasks, unless they are in one module cycle.
 */
internal class ModuleCycleMakeTaskPlan(
    /** `make_<module>`, or `make_<first module>_cycle` for a module cycle, by module name. */
    val name: String,
    /** The name of the MPS build that lists the modules, or the languages of the generators. */
    val buildName: String,
    /** The names of the modules and generators to make, sorted. */
    val moduleNames: List<String>,
    /** The IDs of the modules and generators to make, in the order of [moduleNames]. */
    val moduleIds: List<String>,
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
 * file once, and the languages and devkits that the models of the modules use through [modelLanguages].
 *
 * The **own modules** of the Gradle project are the build solutions of [builds], and the modules listed in their MPS
 * build projects, the **listed modules**. No modules are taken from an MPS build whose build solution doesn't exist or
 * has no MPS build project whose Ant build script is the `buildFile` of the MPS build; planning the module cycle make
 * tasks fails for such an MPS build. Planning the build solution make task reads only the listed modules that the build
 * solutions reach, found by the module IDs in the build models. Planning the module cycle make tasks reads all listed
 * modules.
 *
 * Without a `buildFile`, an MPS build contributes only its build solution: no MPS build project of the build solution
 * can be matched to it.
 */
internal fun planMakeTasks(
    builds: List<ResolvedMpsBuild>,
    pathVariables: Map<String, File>,
    read: FileReader = readFromDisk,
    modelLanguages: ModelLanguagesReader = readModelLanguagesFromDisk,
): MakeTaskPlan {
    val mpsBuildProjects = MpsBuildProjects(pathVariables, read)
    val reader = ModuleReader(read, modelLanguages)
    val buildSolutions = reader.modules(builds.map { it.buildSolutionDescriptor })
    val buildSolutionGraph = ModuleGraph(buildSolutions)
    val listedModules = builds.flatMap {
        mpsBuildProjects.buildProjectOrNull(it, buildSolutionGraph)?.modules().orEmpty()
    }
    val listedDescriptors =
        listedModules
            .flatMap { listed ->
                (listOf(listed.id()) + listed.generators()).map { it to listed.descriptor().toFile() }
            }
            .toMap()
    val reachedGraph = reader.reachableGraph(buildSolutions, listedDescriptors)
    return MakeTaskPlan(planBuildSolutionMakeTask(builds, buildSolutions, reachedGraph, mpsBuildProjects)) {
        val graph = reader.graph(buildSolutions + reader.modules(listedModules.map { it.descriptor().toFile() }))
        planModuleCycleMakeTasks(builds, buildSolutions, graph, mpsBuildProjects)
    }
}

/**
 * The make task plan of the Gradle project with [mpsBuilds] (see [planMakeTasks]), made the first time it is queried.
 * Files are read through [read], which has to read through Gradle providers, so that the configuration cache sees them,
 * and the languages and devkits that models use through [modelLanguages].
 */
internal fun projectMakeTaskPlan(
    mpsBuilds: DomainObjectCollection<MpsBuild>,
    pathVariables: Provider<Map<String, File>>,
    providers: ProviderFactory,
    read: FileReader,
    modelLanguages: ModelLanguagesReader,
): Provider<MakeTaskPlan> {
    val plan by lazy { planMakeTasks(resolvedMpsBuilds(mpsBuilds), pathVariables.get(), read, modelLanguages) }
    return providers.provider { plan }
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
        graph
            .generationClosure(buildSolutions)
            .let { makeTaskFiles(buildSolutions, it.modules + it.generators) }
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
    val made = buildOf.keys.filter { it !in buildSolutionIds }.map { graph.module(it)!! }.filter { it.isMade() }
    val madeIds = made.map { it.id() }.toSet()
    checkOutputsOutsideSources(graph.modules, buildSolutions + made)
    checkOutputsDontOverlap(buildSolutions + made)

    val taskByModule = mutableMapOf<String, ModuleCycleMakeTaskPlan>()
    val result = mutableListOf<ModuleCycleMakeTaskPlan>()
    for (component in graph.stronglyConnectedComponents()) {
        val targets = component.filter(madeIds::contains).map { graph.module(it)!! }.sortedBy { it.name() }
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
        val madeBefore = graph.reachableFrom(targets.map { it.id() }).map { graph.module(it)!! }
        val closure = graph.generationClosure(targets)
        val loaded = (closure.modules + closure.generators + madeBefore).distinct().filter { it !in targets }
        val predecessors =
            loaded
                .filter { it.id() in madeIds }
                .map { checkNotNull(taskByModule[it.id()]) { "${it.name()} is made after the modules that need it." } }
                .distinct()
        val buildProject = buildProjects.getValue(buildName)
        val plan =
            ModuleCycleMakeTaskPlan(
                name = makeTaskName(targets),
                buildName = buildName,
                moduleNames = targets.map { it.name() },
                moduleIds = targets.map { it.id() },
                files = makeTaskFiles(targets, loaded),
                generatorOptions = buildProject.generatorOptions()?.toProtocol() ?: GeneratorOptions.DEFAULTS,
                javaLevel = buildProject.javaLevel(),
                predecessors = predecessors.map { it.name },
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
 * [graph], by the IDs of the modules and their generators. Fails if a listed module doesn't exist or two MPS builds
 * list the same module.
 */
private fun mpsBuildsOfListedModules(
    buildProjects: Map<String, BuildProject>,
    graph: ModuleGraph,
): Map<String, String> {
    val buildOf = linkedMapOf<String, String>()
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
            for (generator in module.generators()) buildOf[generator.id()] = buildName
        }
    }
    return buildOf
}

/** `make_<module>`, or `make_<first module>_cycle` for several [modules] (modules and generators), sorted by name. */
private fun makeTaskName(modules: List<ModuleDescriptor>): String =
    if (modules.size == 1) "make_${modules[0].name()}" else "make_${modules[0].name()}_cycle"

/**
 * Whether a make task generates and compiles the module or generator. Devkits, modules and generators whose classes
 * come from elsewhere (`ext`), and modules and generators without a facet that MPS generates into are only loaded.
 */
private fun ModuleDescriptor.isMade() =
    kind() != ModuleKind.DEVKIT && javaFacet()?.compile() != JavaCompile.EXT && hasGenerationTarget()

/**
 * Fails if MPS writes the same directory for two of [made], the modules and generators that make tasks make, or one
 * inside the other. Each make task caches the directories it writes, so it can't share them with another make task.
 */
private fun checkOutputsDontOverlap(made: List<ModuleDescriptor>) {
    val outputs = made.flatMap { module -> outputDirectoriesOf(module).map { it.toFile().canonicalFile to module } }
    for ((index, first) in outputs.withIndex()) {
        for (second in outputs.subList(index + 1, outputs.size)) {
            if (first.second == second.second) continue
            if (first.first.startsWith(second.first) || second.first.startsWith(first.first)) {
                throw GradleException(
                    "MPS writes ${first.first} for ${first.second.name()} and ${second.first} for " +
                        "${second.second.name()}. Make tasks can't make modules or generators whose output " +
                        "directories overlap; give each its own output directories."
                )
            }
        }
    }
}

/**
 * Fails if MPS writes a directory for one of [made], the modules and generators that make tasks make, inside a source
 * location of one of [modules], or at it. Make tasks read the source locations of the modules they make and load whole,
 * so such a directory would be read by make tasks that don't write it.
 */
private fun checkOutputsOutsideSources(modules: List<ModuleDescriptor>, made: List<ModuleDescriptor>) {
    val outputs = made.flatMap { module -> outputDirectoriesOf(module).map { it.toFile().canonicalFile to module } }
    for (module in modules) {
        for (location in sourcesOf(module).locations) {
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
