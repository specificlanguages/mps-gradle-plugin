package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.ExtraOutputRules
import com.specificlanguages.mps.MPS_HOME_BUILD_PROJECT_MACROS
import com.specificlanguages.mps.deps.LanguageDeps
import com.specificlanguages.mps.deps.ModuleId
import com.specificlanguages.mps.internal.worker.protocol.GeneratorOptions
import java.io.File
import java.nio.file.Path
import org.gradle.api.GradleException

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
    val graph = ModuleGraph(buildSolutions + listedLoaded)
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

private class PlannedModuleCycles(
    val cyclePlans: List<ModuleCycleMakeTaskPlan>,
    val taskByModule: Map<ModuleId, ModuleCycleMakeTaskPlan>,
)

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

        val plannedCycles = planModuleCycles(buildProjects, buildOf, madeIds, buildSolutionIds)
        val variantPlans = planModuleVariants(buildOf, madeIds, buildSolutionIds, plannedCycles.taskByModule)
        val mpsBuildAntTaskPlans = planMpsBuildAntTasks(buildProjects, buildOf)
        return ModulePlans(plannedCycles.cyclePlans, variantPlans, mpsBuildAntTaskPlans)
    }

    private fun planModuleCycles(
        buildProjects: Map<String, LoadedBuildProject>,
        buildOf: Map<ModuleId, String>,
        madeIds: Set<ModuleId>,
        buildSolutionIds: Set<ModuleId>,
    ): PlannedModuleCycles {
        val makeOrder = MakeOrder(graph)
        val taskByModule = mutableMapOf<ModuleId, ModuleCycleMakeTaskPlan>()
        val cyclePlans = mutableListOf<ModuleCycleMakeTaskPlan>()
        for (component in makeOrder.stronglyConnectedComponents()) {
            val targets = component.filter(madeIds::contains).map { graph.module(it)!! }.sortedBy { it.name }
            if (targets.isEmpty()) continue
            val buildName = singleBuildNameOf(targets, buildOf)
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
        return PlannedModuleCycles(cyclePlans, taskByModule)
    }

    private fun singleBuildNameOf(targets: List<LoadedModule>, buildOf: Map<ModuleId, String>): String {
        val buildNames = targets.map { buildOf.getValue(it.id) }.toSet()
        if (buildNames.size > 1) {
            throw GradleException(
                "Modules ${targets.joinToString { it.name }} depend on each other cyclically but belong to " +
                    "different MPS builds (${buildNames.joinToString()})."
            )
        }
        return buildNames.single()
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
                    files = buildList {
                            addAll(descriptors)
                            addAll(sources)
                            addAll(exportedOutputs)
                        }
                            .distinct(),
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
