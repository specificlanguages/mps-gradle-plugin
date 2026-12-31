package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.BundledDependency
import com.specificlanguages.mps.MakeBuildSolutions
import com.specificlanguages.mps.MakeModuleCycle
import com.specificlanguages.mps.MpsExtension
import com.specificlanguages.mps.deps.ModuleId
import com.specificlanguages.mps.internal.ConfigurationNames
import com.specificlanguages.mps.internal.MpsLibraries
import com.specificlanguages.mps.internal.mustRunAfterCleanTasks
import com.specificlanguages.mpsplatformcache.MpsPlatformCachePlugin
import java.io.File
import java.util.concurrent.Callable
import org.gradle.api.NamedDomainObjectProvider
import org.gradle.api.Project
import org.gradle.api.Task
import org.gradle.api.artifacts.Configuration
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.FileCollection
import org.gradle.api.provider.Property
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.TaskProvider
import org.gradle.language.base.plugins.LifecycleBasePlugin

internal const val GENERATE_ANT_BUILD_SCRIPTS_TASK_NAME = "generateAntBuildScripts"
internal const val MAKE_BUILD_SOLUTIONS_USING_BACKEND_TASK_NAME = "makeBuildSolutionsUsingBackend"
internal const val MAKE_BUILD_SOLUTIONS_USING_WORKER_TASK_NAME = "makeBuildSolutionsUsingWorker"
private const val MODULE_CYCLE_MAKE_TASK_GROUP = "mps make"
private val MODULE_DESCRIPTOR_EXTENSIONS = setOf("msd", "mpl", "devkit")

/** Whether [file] is a module descriptor, by its extension, whether or not it exists. */
private fun isModuleDescriptor(file: File): Boolean = file.extension in MODULE_DESCRIPTOR_EXTENSIONS

/**
 * Registers the `mpsMakeWorker` and `executeGenerators` configurations, wires worker and make task defaults, and
 * registers `generateAntBuildScripts` (delegating to `makeBuildSolutionsUsingBackend` by default), `updateModuleDeps`,
 * and `checkModuleDeps`.
 */
internal fun Project.configureMakeTasks(
    mps: MpsExtension,
    libraries: MpsLibraries,
    generateAntBuildScriptsBackend: Property<Task>,
): TaskProvider<Task> {
    val workerConfiguration = registerWorkerConfiguration()
    val executeGeneratorsConfiguration = registerExecuteGeneratorsConfiguration()

    configureMpsWorkerTaskDefaults(mps)
    configureMakeTaskDefaults(libraries)
    configureExtractModuleDepsTaskDefaults(libraries)

    val generateAntBuildScriptsTask =
        registerGenerateAntBuildScriptsTask(
            mps,
            libraries,
            executeGeneratorsConfiguration,
            generateAntBuildScriptsBackend,
        )
    registerModuleDepsTasks(mps, libraries, workerConfiguration)
    return generateAntBuildScriptsTask
}

private fun Project.configureMpsWorkerTaskDefaults(mps: MpsExtension) {
    tasks.withType(DefaultMpsWorkerTask::class.java).configureEach {
        usesService(mps.parallelismService)
        mpsHome.set(mps.mpsHome)
        pathVariables.set(mps.pathVariables)
        environment.set(mps.environment)
        javaLauncher.convention(mps.javaLauncher)
        maxHeapSize.convention("2g")
    }
}

private fun Project.configureMakeTaskDefaults(libraries: MpsLibraries) {
    tasks.withType(DefaultMakeTask::class.java).configureEach {
        mustRunAfterCleanTasks()
        // Each external library directory is an artifact root, which the make worker searches recursively for modules.
        artifactRoots.from(libraries.externalLibraryDirectories)
        workerDirectory.convention(layout.settingsDirectory.dir(".gradle/mps-make-worker"))
        extraOutputPathsByModule.convention(emptyMap())
    }
}

private fun Project.configureExtractModuleDepsTaskDefaults(libraries: MpsLibraries) {
    tasks.withType(DefaultExtractModuleDeps::class.java).configureEach {
        artifactRoots.from(libraries.externalLibraryDirectories)
        workerDirectory.convention(layout.settingsDirectory.dir(".gradle/mps-module-deps-worker"))
    }
}

private fun Project.registerWorkerConfiguration(): NamedDomainObjectProvider<Configuration> =
    configurations.register(ConfigurationNames.MPS_MAKE_WORKER) {
        isCanBeConsumed = false
        isTransitive = false

        defaultDependencies { add(project.dependencies.create(DEFAULT_PROJECT_LOADER_DEPENDENCY)) }
    }

private fun Project.registerExecuteGeneratorsConfiguration(): NamedDomainObjectProvider<Configuration> =
    configurations.register(ConfigurationNames.EXECUTE_GENERATORS) {
        isCanBeConsumed = false

        defaultDependencies { add(project.dependencies.create(DEFAULT_EXECUTE_GENERATORS_DEPENDENCY)) }
    }

/**
 * Registers the `generateAntBuildScripts` lifecycle task, backed by `makeBuildSolutionsUsingBackend` by default, and
 * wires every MPS build's Ant tasks to depend on it. If the Gradle project opts into `makeModulesSeparately()`,
 * [enableMakingModulesSeparatelyInMakeTasks] switches `generateAntBuildScripts` to depend on
 * `makeBuildSolutionsUsingWorker`.
 */
private fun Project.registerGenerateAntBuildScriptsTask(
    mps: MpsExtension,
    libraries: MpsLibraries,
    executeGeneratorsConfiguration: NamedDomainObjectProvider<Configuration>,
    generateAntBuildScriptsBackend: Property<Task>,
): TaskProvider<Task> {
    val makeBuildSolutionsUsingBackendTask =
        tasks.register(
            MAKE_BUILD_SOLUTIONS_USING_BACKEND_TASK_NAME,
            MakeBuildSolutionsUsingBackend::class.java,
        ) {
            description =
                "Generates the Ant build scripts of all MPS builds by making their build solutions using execute-generators."

            usesService(mps.parallelismService)
            mustRunAfterCleanTasks()
            dependsOn(libraries.setupTask)
            mpsHome.set(mps.mpsHome)
            javaLauncher.convention(mps.javaLauncher)
            maxHeapSize.convention("2g")
            pathVariables.set(mps.pathVariables)
            environment.set(mps.environment)
            generateBackendClasspath.from(executeGeneratorsConfiguration)
            buildSolutionDescriptorsByProject.putAll(
                providers.provider {
                    mps.builds.groupBy({ it.mpsProjectDirectory.get() }, { it.buildSolutionDescriptor.get() })
                }
            )
        }

    generateAntBuildScriptsBackend.convention(makeBuildSolutionsUsingBackendTask)

    val generateAntBuildScriptsTask =
        tasks.register(GENERATE_ANT_BUILD_SCRIPTS_TASK_NAME) {
            group = LifecycleBasePlugin.BUILD_GROUP
            description = "Generates the Ant build scripts of all MPS builds by making their build solutions."

            dependsOn(generateAntBuildScriptsBackend)
        }

    mps.builds.configureEach {
        antTasks().forEach { it.configure { dependsOn(generateAntBuildScriptsTask) } }
    }

    return generateAntBuildScriptsTask
}

/** Registers `updateModuleDeps` and `checkModuleDeps` for the MPS projects of this Gradle project. */
private fun Project.registerModuleDepsTasks(
    mps: MpsExtension,
    libraries: MpsLibraries,
    mpsMakeWorkerConfiguration: NamedDomainObjectProvider<Configuration>,
) {
    val projectDirsProvider = providers.provider {
        val dirs = linkedSetOf<File>()
        for (build in mps.builds) {
            dirs.add(build.mpsProjectDirectory.get().asFile)
        }
        if (dirs.isEmpty()) {
            val projectDir = layout.projectDirectory.asFile
            if (projectDir.resolve(".mps").isDirectory) {
                dirs.add(projectDir)
            }
        }
        dirs.toList()
    }

    fun DefaultExtractModuleDeps.configureCommon(check: Boolean) {
        dependsOn(libraries.setupTask)
        mpsProjectDirectories.convention(projectDirsProvider)
        checkOnly.set(check)
        workerClasspath.from(moduleDepsWorkerCodeLocations(), mpsMakeWorkerConfiguration)
    }

    val updateTask =
        tasks.register("updateModuleDeps", DefaultExtractModuleDeps::class.java) {
            group = "build setup"
            description = "Extracts and updates checked-in <descriptor>.deps.json files for all MPS projects."
            configureCommon(check = false)
        }

    tasks.register("checkModuleDeps", DefaultExtractModuleDeps::class.java) {
        group = LifecycleBasePlugin.VERIFICATION_GROUP
        description = "Verifies that checked-in <descriptor>.deps.json files match the MPS projects."
        mustRunAfter(updateTask)
        configureCommon(check = true)
    }
}

/**
 * Registers the cacheable `makeBuildSolutionsUsingWorker` task, switches `generateAntBuildScripts` to depend on it,
 * wires `mpsDistribution` onto make tasks, registers the per-module `make_<module>` tasks for [plan], configures
 * incremental `assemble<Name>` / `check<Name>` tracking, and points each MPS build's `generate<Name>` task at the make
 * tasks instead of Ant.
 */
internal fun Project.enableMakingModulesSeparatelyInMakeTasks(
    plan: MakeTaskPlan,
    mps: MpsExtension,
    libraries: MpsLibraries,
    generateAntBuildScriptsBackend: Property<Task>,
    ignoredBuildConcepts: Set<String>,
) {
    val generateAntBuildScriptsTask = tasks.named(GENERATE_ANT_BUILD_SCRIPTS_TASK_NAME)
    val workerConfiguration = configurations.named(ConfigurationNames.MPS_MAKE_WORKER)
    val mpsDistributionFiles = mpsDistribution(mps.mpsHome)
    tasks.withType(DefaultMakeTask::class.java).configureEach { mpsDistribution.from(mpsDistributionFiles) }

    val sources = SourceFileCollections(objects)
    val externalViews = ExternalModuleViews(libraries)
    val nonOptedInArtifacts = libraries.nonOptedInGradleProjectDependencyArtifactsDirectories
    val makeBuildSolutionsUsingWorkerTask =
        tasks.register(MAKE_BUILD_SOLUTIONS_USING_WORKER_TASK_NAME, DefaultMakeBuildSolutionsUsingWorker::class.java) {
            description =
                "Generates the Ant build scripts of all MPS builds by making their build solutions in the make worker."

            dependsOn(libraries.setupTask)
            workerClasspath.from(workerCodeLocation(), workerConfiguration)
            dependencySources.from(libraries.optedInGradleProjectDependencyBuildSolutions)
            configureBuildSolutions(
                plan.buildSolutions,
                libraries,
                sources,
                externalViews,
                nonOptedInArtifacts,
            )
        }
    generateAntBuildScriptsBackend.set(makeBuildSolutionsUsingWorkerTask)
    configureMpsBuildAntTaskTracking(
        mps,
        plan.mpsBuildAntTracking,
        ignoredBuildConcepts,
        mpsDistributionFiles,
        sources,
    )
    val makeTasksByBuild =
        registerModuleCycleMakeTasks(
            plan.moduleCycles,
            makeBuildSolutionsUsingWorkerTask,
            workerConfiguration,
            mps.bundledDependencies,
            sources,
            externalViews,
            nonOptedInArtifacts,
        )

    for (build in mps.builds) {
        build.generateStepTasks.set(makeTasksByBuild[build.name].orEmpty() + generateAntBuildScriptsTask)
    }
}

private fun Project.mpsDistribution(mpsHome: DirectoryProperty): FileCollection {
    val mpsConfiguration = configurations.named(ConfigurationNames.MPS)
    val mpsPlatformCache = MpsPlatformCachePlugin.getMpsPlatformCache(this)
    return files(
        mpsHome.map { home ->
            val directory = home.asFile
            val extractedByPlatformCache =
                directory.startsWith(mpsPlatformCache.cacheRoot.get().asFile) &&
                    directory == mpsPlatformCache.getMpsRoot(mpsConfiguration).get()
            if (extractedByPlatformCache) mpsPlatformCache.getMpsDistribution(mpsConfiguration).get()
            else home.asFileTree.matching { include("lib/**", "plugins/**", "languages/**") }
        }
    )
}

private fun DefaultMakeBuildSolutionsUsingWorker.configureBuildSolutions(
    buildSolutions: BuildSolutions,
    libraries: MpsLibraries,
    sources: SourceFileCollections,
    externalViews: ExternalModuleViews,
    nonOptedInArtifacts: Provider<FileCollection>,
) {
    val buildSolutionFiles = buildSolutions.files
    moduleIds.set(buildSolutions.moduleIds.map { it.value() })
    if (buildSolutionFiles.modulesToLoad.isNotEmpty()) {
        modulesToLoad.from(buildSolutionFiles.modulesToLoad)
        modulesToLoad.from(
            libraries.optedInGradleProjectDependencyBuildSolutions.map { other -> other.filter(::isModuleDescriptor) }
        )
    }
    outputDirectories.from(buildSolutionFiles.outputDirectories)
    listedModuleDescriptors.from(buildSolutionFiles.listedModuleDescriptors)
    antBuildScripts.from(buildSolutionFiles.antBuildScripts)
    extraOutputPathsByModule.set(buildSolutions.extraOutputPathsByModule.mapKeys { (id, _) -> id.value() })
    declareInputs(buildSolutionFiles, sources)
    wireExternalModules(buildSolutions.externalModuleIds, externalViews, nonOptedInArtifacts)
}

private fun Project.registerModuleCycleMakeTasks(
    moduleCycles: List<ModuleCycle>,
    makeBuildSolutionsUsingWorkerTask: TaskProvider<out MakeBuildSolutions>,
    workerConfiguration: NamedDomainObjectProvider<Configuration>,
    bundledDependencies: Collection<BundledDependency>,
    sources: SourceFileCollections,
    externalViews: ExternalModuleViews,
    nonOptedInArtifacts: Provider<FileCollection>,
): Map<String, List<TaskProvider<out MakeModuleCycle>>> {
    val registered = moduleCycles.map { cycle ->
        cycle to
            tasks.register(cycle.gradleTaskName, DefaultMakeModuleCycle::class.java) {
                group = MODULE_CYCLE_MAKE_TASK_GROUP
                description = "Generates and compiles ${cycle.moduleNames.joinToString()}."

                workerClasspath.from(workerCodeLocation(), workerConfiguration)
                moduleIds.set(cycle.moduleIds.map { it.value() })
                extraOutputPathsByModule.set(cycle.extraOutputPathsByModule.mapKeys { (id, _) -> id.value() })
                modulesToLoad.from(cycle.files.modulesToLoad)
                outputDirectories.from(cycle.files.outputDirectories)
                declareInputs(cycle.files, sources)
                wireExternalModules(cycle.externalModuleIds, externalViews, nonOptedInArtifacts)
                generatorOptions.set(cycle.generatorOptions)
                javaLevel.set(cycle.javaLevel)

                dependsOn(cycle.predecessors)
                if (cycle.runsAfterBuildSolutionMakeTask) dependsOn(makeBuildSolutionsUsingWorkerTask)
                dependsOn(Callable { cycle.bundledDependencyTasks(bundledDependencies) })
            }
    }
    return registered.groupBy({ it.first.mpsBuildName }, { it.second })
}

private fun DefaultMakeTask.wireExternalModules(
    externalIds: List<ModuleId>,
    externalViews: ExternalModuleViews,
    nonOptedInArtifacts: Provider<FileCollection>,
) {
    externalModuleIds.set(externalIds.map { it.value() })
    if (externalIds.isEmpty()) return
    artifactRoots.from(nonOptedInArtifacts)
    for (externalId in externalIds) {
        modulesToLoad.from(externalViews.descriptorsOf(externalId))
        dependencyOutputs.from(externalViews.nonDescriptorsOf(externalId))
    }
}

private class ExternalModuleViews(private val libraries: MpsLibraries) {
    private val descriptors = mutableMapOf<ModuleId, Provider<FileCollection>>()
    private val outputs = mutableMapOf<ModuleId, Provider<FileCollection>>()

    fun descriptorsOf(moduleId: ModuleId): Provider<FileCollection> =
        descriptors.getOrPut(moduleId) {
            libraries.gradleProjectDependencyModuleOutputs(moduleId).map { it.filter(::isModuleDescriptor) }
        }

    fun nonDescriptorsOf(moduleId: ModuleId): Provider<FileCollection> =
        outputs.getOrPut(moduleId) {
            libraries.gradleProjectDependencyModuleOutputs(moduleId).map {
                it.filter { file -> !isModuleDescriptor(file) }
            }
        }
}

private fun DefaultMakeTask.declareInputs(files: MakeTaskFiles, sources: SourceFileCollections) {
    moduleSources.from(files.moduleSources.map(sources::of))
    dependencySources.from(files.dependencySources.map(sources::of))
    dependencyOutputs.from(files.dependencyOutputs)
}
