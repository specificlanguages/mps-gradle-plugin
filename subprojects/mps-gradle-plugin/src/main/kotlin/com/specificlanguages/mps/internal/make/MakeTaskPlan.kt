package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.BundledDependency
import com.specificlanguages.mps.ExtraOutputRules
import com.specificlanguages.mps.MPS_HOME_BUILD_PROJECT_MACROS
import com.specificlanguages.mps.MainBuild
import com.specificlanguages.mps.MpsBuild
import com.specificlanguages.mps.deps.LanguageDeps
import com.specificlanguages.mps.deps.ModuleId
import com.specificlanguages.mps.internal.worker.protocol.GeneratorOptions
import java.io.File
import java.nio.file.Path
import org.gradle.api.GradleException
import org.gradle.api.NamedDomainObjectProvider
import org.gradle.api.tasks.Sync

/** An **MPS build** with the values of its properties that planning the make tasks uses. */
internal class ResolvedMpsBuild(
    val name: String,
    val buildSolutionDescriptor: File,
    /** The `antBuildScript` of the MPS build, if set. Without it, the modules of the MPS build can't be planned. */
    val antBuildScript: File?,
    /** Whether consumers may depend on the build's modules: published main builds only. */
    val published: Boolean = true,
)

/** The **MPS builds** [mpsBuilds] with the values of their properties. */
internal fun resolvedMpsBuilds(mpsBuilds: Collection<MpsBuild>): List<ResolvedMpsBuild> = mpsBuilds.map { build ->
    ResolvedMpsBuild(
        build.name,
        build.buildSolutionDescriptor.get().asFile,
        build.antBuildScript.orNull?.asFile,
        published = (build as? MainBuild)?.published?.get() ?: false,
    )
}

/**
 * The make tasks and published module variants of a Gradle project, planned by [planMakeTasks]: the build solution make
 * task, the module cycle make tasks of the modules that the MPS builds list, and the module variants of published main
 * builds.
 */
internal class MakeTaskPlan(
    /** The build solution make task, `generateBuildScripts`. */
    val buildSolutionPlan: BuildSolutionMakeTaskPlan,
    /** The module cycle make tasks, dependencies first. */
    val moduleCyclePlans: List<ModuleCycleMakeTaskPlan>,
    /** The published module variants of published main builds, with their export closures and building tasks. */
    val moduleVariantPlans: List<ModuleVariantPlan>,
    /** Inputs, test report files, and unknown build concepts for `assemble<Name>` / `check<Name>` tasks. */
    val mpsBuildAntTaskPlans: Map<String, MpsBuildAntTaskPlan> = emptyMap(),
    /**
     * Checked-in `<descriptor>.deps.json` files missing for existing descriptors. Non-empty when a Gradle project opted
     * into `makeModulesSeparately()` before running `updateModuleDeps`; configuration still succeeds so
     * `updateModuleDeps` can run, while make tasks fail at execution time.
     */
    val missingDepsFiles: List<File> = emptyList(),
) {
    /** All resolved extra output directories of the Gradle project's make tasks, for cleaning. */
    val extraOutputDirectories: List<File>
        get() =
            (buildSolutionPlan.extraOutputDirectories + moduleCyclePlans.flatMap { it.extraOutputDirectories })
                .distinct()
}

private class ModulePlans(
    val cyclePlans: List<ModuleCycleMakeTaskPlan>,
    val variantPlans: List<ModuleVariantPlan>,
    val mpsBuildAntTaskPlans: Map<String, MpsBuildAntTaskPlan>,
)

/** Plan for the build solution make task (`generateBuildScripts`) and the `buildSolutions` variant exports. */
internal class BuildSolutionMakeTaskPlan(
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
        return descriptors +
            closure.files +
            (publishedModules + closure.modules).flatMap { sourcesOf(it, pathVariables).locations }.distinct()
    }
}

/**
 * A module cycle make task: makes one module, or the modules of one module cycle. A language and its generators are
 * made by separate make tasks, unless they are in one module cycle.
 */
internal class ModuleCycleMakeTaskPlan(
    /** `make_<module>`, or `make_<first module>_cycle` for a module cycle, by module name. */
    val gradleTaskName: String,
    /** The name of the MPS build that lists the modules, or the languages of the generators. */
    val mpsBuildName: String,
    /** The names of the modules to make, sorted. */
    val moduleNames: List<String>,
    /** The IDs of the modules to make, in the order of [moduleNames]. */
    val moduleIds: List<ModuleId>,
    val files: MakeTaskFiles,
    /** The generator options of the MPS build. */
    val generatorOptions: GeneratorOptions,
    /** The Java level of the MPS build, if it sets one. */
    val javaLevel: String?,
    /** The names of the module cycle make tasks that make modules that this one loads, which run before it. */
    val predecessors: List<String>,
    /** Whether the task loads a build solution, which the build solution make task makes and must run before it. */
    val runsAfterBuildSolutionMakeTask: Boolean,
    /** Sorted IDs of external modules in the generation closure of the modules to make. */
    val externalModuleIds: List<ModuleId>,
    /** Normalized relative paths of extra output directories for the modules to make, keyed by module ID. */
    val extraOutputPathsByModule: Map<ModuleId, List<String>>,
    /** Extra output directories resolved for the modules to make, for cleaning. */
    val extraOutputDirectories: List<File>,
    private val bundledDependencyMatcher: BundledDependencyMatcher,
) {
    /** Whether [directory] is in the directory of a module that the task makes or loads. */
    fun hasModuleDirectoryContaining(directory: File): Boolean = bundledDependencyMatcher.matches(directory)

    /** The resolve tasks of [bundledDependencies] whose destination is in a module that the task makes or loads. */
    fun bundledDependencyTasks(
        bundledDependencies: Collection<BundledDependency>
    ): List<NamedDomainObjectProvider<Sync>> = bundledDependencyMatcher.resolveTasksOf(bundledDependencies)
}

/**
 * What a published module exposes to other Gradle projects: the descriptors, sources and make outputs of the module and
 * its export closure, the tasks that build them, and external modules to forward from upstream Gradle projects.
 */
internal class ModuleVariantPlan(
    val moduleId: ModuleId,
    val moduleName: String,
    val files: List<File>,
    val makeTaskNames: List<String>,
    val includesBuildSolutions: Boolean,
    val externalModuleIds: List<ModuleId>,
    private val bundledDependencyMatcher: BundledDependencyMatcher,
) {
    /** The resolve tasks of [bundledDependencies] whose destination is in a module included in this variant. */
    fun bundledDependencyTasks(
        bundledDependencies: Collection<BundledDependency>
    ): List<NamedDomainObjectProvider<Sync>> = bundledDependencyMatcher.resolveTasksOf(bundledDependencies)
}

/**
 * Plans the make tasks of a Gradle project with the MPS builds [builds]. Reads checked-in `<descriptor>.deps.json`
 * files through [read], each file once.
 */
internal fun planMakeTasks(
    builds: List<ResolvedMpsBuild>,
    pathVariables: Map<String, File>,
    read: FileReader = readFromDisk,
    extraOutputs: ExtraOutputRules = ExtraOutputRules.EMPTY,
): MakeTaskPlan = planMakeTasks(builds, pathVariables, ModuleDepsReader(read), extraOutputs)

/** Plans the make tasks of a Gradle project with the MPS builds [builds], reusing [moduleDepsReader]. */
internal fun planMakeTasks(
    builds: List<ResolvedMpsBuild>,
    pathVariables: Map<String, File>,
    moduleDepsReader: ModuleDepsReader,
    extraOutputs: ExtraOutputRules = ExtraOutputRules.EMPTY,
): MakeTaskPlan {
    val pathVariablePaths = pathVariables.mapValues { it.value.toPath() }
    val buildSolutions = moduleDepsReader.modules(builds.map { it.buildSolutionDescriptor })
    val listedModules = builds.flatMap {
        moduleDepsReader.buildProjectOrNull(it)?.listedModules(pathVariablePaths).orEmpty()
    }
    val listedLoaded =
        if (moduleDepsReader.missingDepsFiles.isEmpty()) {
            moduleDepsReader.modules(listedModules.map { it.descriptor().toFile() })
        } else {
            emptyList()
        }
    val graph = moduleDepsReader.graph(buildSolutions + listedLoaded)
    val outputs = outputDirectories(graph, extraOutputs, pathVariablePaths)
    val buildSolutionPlan =
        planBuildSolutionMakeTask(builds, buildSolutions, graph, moduleDepsReader, pathVariablePaths, outputs)
    val missingDeps = moduleDepsReader.missingDepsFiles
    return if (missingDeps.isNotEmpty()) {
        MakeTaskPlan(buildSolutionPlan, emptyList(), emptyList(), emptyMap(), missingDeps)
    } else {
        val modulePlans =
            ModuleCyclePlanner(builds, buildSolutions, graph, moduleDepsReader, pathVariablePaths, outputs).plan()
        MakeTaskPlan(
            buildSolutionPlan,
            modulePlans.cyclePlans,
            modulePlans.variantPlans,
            modulePlans.mpsBuildAntTaskPlans,
        )
    }
}

private fun planBuildSolutionMakeTask(
    builds: List<ResolvedMpsBuild>,
    buildSolutions: List<LoadedModule>,
    graph: ModuleGraph,
    moduleDepsReader: ModuleDepsReader,
    pathVariables: Map<String, Path>,
    outputs: OutputDirectories,
): BuildSolutionMakeTaskPlan {
    val descriptors = builds.map { it.buildSolutionDescriptor }.distinct()
    val buildProjects =
        builds
            .filter { it.antBuildScript != null }
            .map { it.buildSolutionDescriptor }
            .distinct()
            .flatMap {
                moduleDepsReader.buildProjectsOf(it)
            }
    val closure = graph.generationClosure(buildSolutions)
    val files =
        makeTaskFiles(buildSolutions, closure.modules, outputs, pathVariables).let { files ->
            files.copy(
                modulesToLoad = (descriptors + files.modulesToLoad).distinct(),
                dependencyOutputs = emptyList(),
                listedModuleDescriptors =
                    buildProjects
                        .flatMap { it.listedModules(pathVariables) }
                        .map { it.descriptor().toFile() }
                        .distinct(),
                antBuildScripts = buildProjects.map { it.antBuildScript.toFile() }.distinct(),
            )
        }
    return BuildSolutionMakeTaskPlan(
        files,
        buildSolutions.map { it.id },
        closure.external.sortedBy { it.value() },
        graph,
        pathVariables,
        extraOutputPathsByModule = outputs.extraOutputPathsByModuleOf(buildSolutions),
        extraOutputDirectories = outputs.extraOutputDirectoriesOf(buildSolutions),
    )
}

private class ModuleCyclePlanner(
    private val builds: List<ResolvedMpsBuild>,
    private val buildSolutions: List<LoadedModule>,
    private val graph: ModuleGraph,
    private val moduleDepsReader: ModuleDepsReader,
    private val pathVariables: Map<String, Path>,
    private val outputs: OutputDirectories,
) {
    fun plan(): ModulePlans {
        val buildProjects = builds.sortedBy { it.name }.associate { it.name to moduleDepsReader.buildProject(it) }
        val buildOf = mpsBuildsOfListedModules(buildProjects, graph, pathVariables)
        val buildSolutionIds = buildSolutions.map { it.id }.toSet()
        val made = buildOf.keys.filter { it !in buildSolutionIds }.map { graph.module(it)!! }.filter { it.isMade }
        val madeIds = made.map { it.id }.toSet()
        val outputsWritten = outputs.writtenDirectories(buildSolutions + made)
        checkOutputsOutsideSources(graph.modules, outputsWritten, pathVariables)
        checkOutputsDontOverlap(outputsWritten)

        val makeOrder = MakeOrder(graph)
        val taskByModule = mutableMapOf<ModuleId, ModuleCycleMakeTaskPlan>()
        val cyclePlans = mutableListOf<ModuleCycleMakeTaskPlan>()
        for (component in makeOrder.stronglyConnectedComponents()) {
            val targets = component.filter(madeIds::contains).map { graph.module(it)!! }.sortedBy { it.name }
            if (targets.isEmpty()) continue
            val buildNames = targets.map { buildOf.getValue(it.id) }.toSet()
            if (buildNames.size > 1) {
                throw GradleException(
                    "Modules ${targets.joinToString { it.name }} depend on each other cyclically but belong to " +
                        "different MPS builds (${buildNames.joinToString()})."
                )
            }
            val buildName = buildNames.single()
            val madeBefore = makeOrder.reachableFrom(targets.map { it.id }).map { graph.module(it)!! }
            val closure = graph.generationClosure(targets)
            val loaded = (closure.modules + madeBefore).distinct().filter { it !in targets }
            val predecessors =
                loaded
                    .filter { it.id in madeIds }
                    .map {
                        checkNotNull(taskByModule[it.id]) { "${it.name} is made after the modules that need it." }
                    }
                    .distinct()
            val buildProject = buildProjects.getValue(buildName)
            val plan =
                ModuleCycleMakeTaskPlan(
                    gradleTaskName = "make_${targets[0].name}" + if (targets.size > 1) "_cycle" else "",
                    mpsBuildName = buildName,
                    moduleNames = targets.map { it.name },
                    moduleIds = targets.map { it.id },
                    files = makeTaskFiles(targets, loaded, outputs, pathVariables),
                    generatorOptions = generatorOptionsOf(buildProject),
                    javaLevel = buildProject.deps.javaLevel(),
                    predecessors = predecessors.map { it.gradleTaskName },
                    runsAfterBuildSolutionMakeTask = loaded.any { it.id in buildSolutionIds },
                    externalModuleIds = closure.external.sortedBy { it.value() },
                    extraOutputPathsByModule = outputs.extraOutputPathsByModuleOf(targets),
                    extraOutputDirectories = outputs.extraOutputDirectoriesOf(targets),
                    bundledDependencyMatcher = BundledDependencyMatcher(targets + loaded),
                )
            cyclePlans.add(plan)
            targets.forEach { taskByModule[it.id] = plan }
        }
        val variantPlans = planModuleVariants(buildOf, madeIds, buildSolutionIds, taskByModule)
        val mpsBuildAntTaskPlans = planMpsBuildAntTasks(buildProjects, buildOf)
        return ModulePlans(cyclePlans, variantPlans, mpsBuildAntTaskPlans)
    }

    private fun planMpsBuildAntTasks(
        buildProjects: Map<String, LoadedBuildProject>,
        buildOf: Map<ModuleId, String>,
    ): Map<String, MpsBuildAntTaskPlan> {
        val modulesByBuild = linkedMapOf<String, MutableList<LoadedModule>>()
        for ((moduleId, buildName) in buildOf) {
            modulesByBuild.getOrPut(buildName) { mutableListOf() }.add(graph.module(moduleId)!!)
        }
        return buildProjects.mapValues { (buildName, buildProject) ->
            val modules = modulesByBuild[buildName].orEmpty()
            val moduleSources = modules.map { sourcesOf(it, pathVariables) }
            val buildInputs = buildProject.buildInputs(pathVariables, MPS_HOME_BUILD_PROJECT_MACROS)
            MpsBuildAntTaskPlan(
                moduleDescriptors = modules.map { it.file.toFile() }.distinct(),
                moduleSources = moduleSources,
                moduleOutputs = outputs.assembleInputsOf(modules, includeClasses = buildProject.useMakeTask),
                buildInputs = buildInputs,
                testReportFiles = buildProject.testReportFiles(pathVariables).map { it.toFile() },
                unknownConcepts = buildProject.unknownConcepts,
                bundledDependencyMatcher = BundledDependencyMatcher(modules),
            )
        }
    }

    private fun generatorOptionsOf(buildProject: LoadedBuildProject): GeneratorOptions =
        buildProject.deps.generatorOptions()?.let {
            GeneratorOptions(
                it.strict(),
                it.parallelThreads(),
                it.inplace(),
                it.hideWarnings(),
                it.createStaticRefs(),
            )
        } ?: GeneratorOptions.DEFAULTS

    private fun planModuleVariants(
        buildOf: Map<ModuleId, String>,
        madeIds: Set<ModuleId>,
        buildSolutionIds: Set<ModuleId>,
        taskByModule: Map<ModuleId, ModuleCycleMakeTaskPlan>,
    ): List<ModuleVariantPlan> {
        val publishedBuilds = builds.filter { it.published }.map { it.name }.toSet()
        return buildOf.entries
            .filter { (_, buildName) -> buildName in publishedBuilds }
            .map { (moduleId, _) ->
                val module = graph.module(moduleId)!!
                val closure = graph.exportClosure(module)
                val closedModules = closure.modules
                val descriptors = closure.files
                val sources = closedModules.flatMap { sourcesOf(it, pathVariables).locations }.distinct()
                val exportedOutputs = outputs.of(closedModules.filter { it.id in madeIds || it.id in buildSolutionIds })
                ModuleVariantPlan(
                    moduleId = moduleId,
                    moduleName = module.name,
                    files = (descriptors + sources + exportedOutputs).distinct(),
                    makeTaskNames = closedModules.mapNotNull { taskByModule[it.id]?.gradleTaskName }.distinct(),
                    includesBuildSolutions = closedModules.any { it.id in buildSolutionIds },
                    externalModuleIds = closure.external.sortedBy { it.value() },
                    bundledDependencyMatcher = BundledDependencyMatcher(closedModules),
                )
            }
    }
}

private fun mpsBuildsOfListedModules(
    buildProjects: Map<String, LoadedBuildProject>,
    graph: ModuleGraph,
    pathVariables: Map<String, Path>,
): Map<ModuleId, String> {
    val buildOf = linkedMapOf<ModuleId, String>()
    for ((buildName, buildProject) in buildProjects) {
        for (listed in buildProject.listedModules(pathVariables)) {
            val module =
                graph.module(listed.descriptor().toFile())
                    ?: throw GradleException(
                        "Module ${listed.name()} of MPS build $buildName not found: ${listed.descriptor()} doesn't " +
                            "exist."
                    )
            val existing = buildOf.putIfAbsent(module.id, buildName)
            if (existing != null && existing != buildName) {
                throw GradleException(
                    "Module ${module.name} is part of MPS builds $existing and $buildName. A module can be made by " +
                        "one MPS build only."
                )
            }
            val langDeps = module.deps as? LanguageDeps
            if (langDeps != null) {
                for (generator in langDeps.generators()) buildOf[generator] = buildName
            }
        }
    }
    return buildOf
}

private fun checkOutputsDontOverlap(outputs: List<Pair<File, LoadedModule>>) {
    for ((index, first) in outputs.withIndex()) {
        val (directory, writer) = first
        for ((otherDirectory, otherWriter) in outputs.subList(index + 1, outputs.size)) {
            if (!directory.startsWith(otherDirectory) && !otherDirectory.startsWith(directory)) continue
            if (writer == otherWriter) {
                throw GradleException(
                    "MPS writes overlapping output directories $directory and $otherDirectory for ${writer.name}. " +
                        "Make tasks can't cache nested output directories; configure non-overlapping output " +
                        "directories."
                )
            }
            throw GradleException(
                "MPS writes $directory for ${writer.name} and $otherDirectory for ${otherWriter.name}. " +
                    "Make tasks can't make modules whose output directories overlap; give each " +
                    "its own output directories."
            )
        }
    }
}

private fun checkOutputsOutsideSources(
    modules: List<LoadedModule>,
    outputs: List<Pair<File, LoadedModule>>,
    pathVariables: Map<String, Path>,
) {
    for (module in modules) {
        for (location in sourcesOf(module, pathVariables).locations) {
            val canonicalLocation = location.canonicalFile
            val (output, writer) =
                outputs.firstOrNull { (out, _) ->
                    out.startsWith(canonicalLocation) || canonicalLocation.startsWith(out)
                } ?: continue
            val message =
                if (output.startsWith(canonicalLocation)) {
                    "$location, a model root or Java library of module ${module.name}, contains $output, which " +
                        "MPS writes for module ${writer.name}. Make tasks can't make modules whose sources " +
                        "contain generated files; move the model root or the output directory."
                } else {
                    "$output, which MPS writes for module ${writer.name}, contains $location, a model root or " +
                        "Java library of module ${module.name}. Make tasks delete their output directories " +
                        "before running; move the model root or the output directory."
                }
            throw GradleException(message)
        }
    }
}
