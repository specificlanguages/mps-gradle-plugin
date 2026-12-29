package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.BundledDependency
import com.specificlanguages.mps.DefaultMpsExtension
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
import org.gradle.api.GradleException
import org.gradle.api.NamedDomainObjectProvider
import org.gradle.api.Project
import org.gradle.api.artifacts.Configuration
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.FileCollection
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.TaskProvider
import org.gradle.language.base.plugins.LifecycleBasePlugin

internal const val GENERATE_BUILD_SCRIPTS_TASK_NAME = "generateBuildScripts"
private const val MODULE_CYCLE_MAKE_TASK_GROUP = "mps make"
private val MODULE_DESCRIPTOR_EXTENSIONS = setOf("msd", "mpl", "devkit")

/** Whether [file] is a module descriptor, by its extension, whether or not it exists. */
private fun isModuleDescriptor(file: File): Boolean = file.extension in MODULE_DESCRIPTOR_EXTENSIONS

/**
 * Registers the `mpsMakeWorker` and `executeGenerators` configurations, wires worker and make task defaults, and
 * registers `generateBuildScripts`, `updateModuleDeps`, and `checkModuleDeps`.
 */
internal fun Project.configureMakeTasks(
    mps: DefaultMpsExtension,
    libraries: MpsLibraries,
    missingDepsGuard: MissingDepsGuard,
): TaskProvider<out MakeBuildSolutions> {
    val workerConfiguration = registerWorkerConfiguration()
    val executeGeneratorsConfiguration = registerExecuteGeneratorsConfiguration()

    configureMpsWorkerTaskDefaults(mps)
    configureMakeTaskDefaults(libraries, missingDepsGuard)
    configureExtractModuleDepsTaskDefaults(libraries)

    val generateBuildScriptsTask =
        registerGenerateBuildScriptsTask(mps, libraries, executeGeneratorsConfiguration, missingDepsGuard)
    registerModuleDepsTasks(mps, libraries, workerConfiguration)
    return generateBuildScriptsTask
}

private fun Project.configureMpsWorkerTaskDefaults(mps: DefaultMpsExtension) {
    tasks.withType(DefaultMpsWorkerTask::class.java).configureEach {
        usesService(mps.parallelismService)
        mpsHome.set(mps.mpsHome)
        pathVariables.set(mps.pathVariables)
        environment.set(mps.environment)
        javaLauncher.convention(mps.javaLauncher)
        maxHeapSize.convention("2g")
    }
}

private fun Project.configureMakeTaskDefaults(libraries: MpsLibraries, missingDepsGuard: MissingDepsGuard) {
    tasks.withType(DefaultMakeTask::class.java).configureEach {
        mustRunAfterCleanTasks()
        // Each external library directory is an artifact root, which the make worker searches recursively for modules.
        // Skip wiring it when .deps.json files are missing so resolveMpsLibraries does not run before
        // requireModuleDeps.
        artifactRoots.from(missingDepsGuard.onlyWhenDepsPresent(libraries.externalLibraryDirectories))
        workerDirectory.convention(layout.buildDirectory.dir("tmp/mpsMakeWorker"))
        extraOutputPathsByModule.convention(emptyMap())
    }
}

private fun Project.configureExtractModuleDepsTaskDefaults(libraries: MpsLibraries) {
    tasks.withType(DefaultExtractModuleDeps::class.java).configureEach {
        artifactRoots.from(libraries.externalLibraryDirectories)
        workerDirectory.convention(layout.buildDirectory.dir("tmp/mpsModuleDepsWorker"))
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
 * Registers `generateBuildScripts` in its default `execute-generators` mode and wires every MPS build's Ant tasks to
 * depend on it. If the Gradle project opts into `makeModulesSeparately()`, [enableMakingModulesSeparatelyInMakeTasks]
 * reconfigures it to run in the cacheable make worker.
 */
private fun Project.registerGenerateBuildScriptsTask(
    mps: DefaultMpsExtension,
    libraries: MpsLibraries,
    executeGeneratorsConfiguration: NamedDomainObjectProvider<Configuration>,
    missingDepsGuard: MissingDepsGuard,
): TaskProvider<out MakeBuildSolutions> {
    val generateBuildScriptsTask =
        tasks.register(GENERATE_BUILD_SCRIPTS_TASK_NAME, DefaultMakeBuildSolutions::class.java) {
            group = LifecycleBasePlugin.BUILD_GROUP
            description = "Generates the Ant build scripts of all MPS builds by making their build solutions."

            dependsOn(missingDepsGuard.orElse(libraries.setupTask))
            useExecuteGenerators.convention(true)
            generateBackendClasspath.from(executeGeneratorsConfiguration)
            buildSolutionDescriptorsByProject.putAll(
                providers.provider {
                    mps.builds.groupBy({ it.mpsProjectDirectory.get() }, { it.buildSolutionDescriptor.get() })
                }
            )
            moduleIds.convention(emptyList())
            externalModuleIds.convention(emptyList())

            if (!mps.makesModulesSeparately) {
                stateTrackingDisabled = true
                doNotTrackState(
                    "Using execute-generators; Ant build scripts are tracked only after mps.makeModulesSeparately()"
                )
            }
        }

    mps.builds.configureEach {
        antTasks().forEach { it.configure { dependsOn(generateBuildScriptsTask) } }
    }

    return generateBuildScriptsTask
}

/** Registers `updateModuleDeps` and `checkModuleDeps` for the MPS projects of this Gradle project. */
private fun Project.registerModuleDepsTasks(
    mps: DefaultMpsExtension,
    libraries: MpsLibraries,
    mpsMakeWorkerConfiguration: NamedDomainObjectProvider<Configuration>,
) {
    val projectDirsProvider = providers.provider {
        val dirs = linkedSetOf<File>()
        for (build in mps.builds) {
            dirs.add(build.mpsProjectDirectory.get().asFile)
        }
        dirs.addAll(mps.discoveredMpsProjects)
        if (dirs.isEmpty()) {
            val rootDir = layout.projectDirectory.asFile
            if (rootDir.resolve(".mps").isDirectory) {
                dirs.add(rootDir)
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
 * Switches `generateBuildScripts` to the make worker, wires `mpsDistribution` onto make tasks, registers the per-module
 * `make_<module>` tasks for [plan], configures incremental `assemble<Name>` / `check<Name>` tracking, and points each
 * MPS build's `generate<Name>` task at the make tasks instead of Ant.
 */
internal fun Project.enableMakingModulesSeparatelyInMakeTasks(
    plan: MakeTaskPlan,
    mps: MpsExtension,
    libraries: MpsLibraries,
    ignoredBuildConcepts: Set<String>,
) {
    val generateBuildScriptsTask = tasks.named(GENERATE_BUILD_SCRIPTS_TASK_NAME, DefaultMakeBuildSolutions::class.java)
    val workerConfiguration = configurations.named(ConfigurationNames.MPS_MAKE_WORKER)
    val mpsDistributionFiles = mpsDistribution(mps.mpsHome)
    tasks.withType(DefaultMakeTask::class.java).configureEach { mpsDistribution.from(mpsDistributionFiles) }

    reconfigureGenerateBuildScriptsForMakeWorker(generateBuildScriptsTask, workerConfiguration)

    val makeTasksByBuild =
        if (plan.missingDepsFiles.isNotEmpty()) {
            emptyMap()
        } else {
            val sources = SourceFileCollections(objects)
            val externalViews = ExternalModuleViews(libraries)
            val nonOptedInArtifacts = libraries.nonOptedInGradleProjectDependencyArtifactsDirectories
            generateBuildScriptsTask.configure {
                dependencySources.from(libraries.optedInGradleProjectDependencyBuildSolutions)
                configureBuildSolutionPlan(
                    plan.buildSolutionPlan,
                    libraries,
                    sources,
                    externalViews,
                    nonOptedInArtifacts,
                )
            }
            configureMpsBuildAntTaskTracking(
                mps,
                plan.mpsBuildAntTaskPlans,
                ignoredBuildConcepts,
                mpsDistributionFiles,
                sources,
            )
            registerModuleCycleMakeTasks(
                plan.moduleCyclePlans,
                generateBuildScriptsTask,
                workerConfiguration,
                mps.bundledDependencies,
                sources,
                externalViews,
                nonOptedInArtifacts,
            )
        }

    for (build in mps.builds) {
        build.generateStepTasks.set(makeTasksByBuild[build.name].orEmpty() + generateBuildScriptsTask)
    }
}

private fun reconfigureGenerateBuildScriptsForMakeWorker(
    generateBuildScriptsTask: TaskProvider<DefaultMakeBuildSolutions>,
    workerConfiguration: NamedDomainObjectProvider<Configuration>,
) {
    generateBuildScriptsTask.configure {
        if (stateTrackingDisabled) {
            throw GradleException(
                "Task '$GENERATE_BUILD_SCRIPTS_TASK_NAME' was already realized before mps.makeModulesSeparately() " +
                    "was called, so Gradle disabled state tracking on it. Configure it lazily with " +
                    "tasks.named(\"$GENERATE_BUILD_SCRIPTS_TASK_NAME\") { ... } or call " +
                    "mps.makeModulesSeparately() earlier."
            )
        }
        useExecuteGenerators.set(false)
        generateBackendClasspath.setFrom(emptyList<Any>())
        workerClasspath.setFrom(workerCodeLocation(), workerConfiguration)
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

private fun DefaultMakeBuildSolutions.configureBuildSolutionPlan(
    buildSolutionPlan: BuildSolutionMakeTaskPlan,
    libraries: MpsLibraries,
    sources: SourceFileCollections,
    externalViews: ExternalModuleViews,
    nonOptedInArtifacts: Provider<FileCollection>,
) {
    val buildSolutionFiles = buildSolutionPlan.files
    moduleIds.set(buildSolutionPlan.moduleIds.map { it.value() })
    if (buildSolutionFiles.modulesToLoad.isNotEmpty()) {
        modulesToLoad.from(buildSolutionFiles.modulesToLoad)
        modulesToLoad.from(
            libraries.optedInGradleProjectDependencyBuildSolutions.map { other -> other.filter(::isModuleDescriptor) }
        )
    }
    outputDirectories.from(buildSolutionFiles.outputDirectories)
    listedModuleDescriptors.from(buildSolutionFiles.listedModuleDescriptors)
    antBuildScripts.from(buildSolutionFiles.antBuildScripts)
    extraOutputPathsByModule.set(buildSolutionPlan.extraOutputPathsByModule.mapKeys { (id, _) -> id.value() })
    declareInputs(buildSolutionFiles, sources)
    wireExternalModules(buildSolutionPlan.externalModuleIds, externalViews, nonOptedInArtifacts)
}

private fun Project.registerModuleCycleMakeTasks(
    cyclePlans: List<ModuleCycleMakeTaskPlan>,
    generateBuildScriptsTask: TaskProvider<out MakeBuildSolutions>,
    workerConfiguration: NamedDomainObjectProvider<Configuration>,
    bundledDependencies: Collection<BundledDependency>,
    sources: SourceFileCollections,
    externalViews: ExternalModuleViews,
    nonOptedInArtifacts: Provider<FileCollection>,
): Map<String, List<TaskProvider<out MakeModuleCycle>>> {
    val registered = cyclePlans.map { cyclePlan ->
        cyclePlan to
            tasks.register(cyclePlan.gradleTaskName, DefaultMakeModuleCycle::class.java) {
                group = MODULE_CYCLE_MAKE_TASK_GROUP
                description = "Generates and compiles ${cyclePlan.moduleNames.joinToString()}."

                workerClasspath.from(workerCodeLocation(), workerConfiguration)
                moduleIds.set(cyclePlan.moduleIds.map { it.value() })
                extraOutputPathsByModule.set(cyclePlan.extraOutputPathsByModule.mapKeys { (id, _) -> id.value() })
                modulesToLoad.from(cyclePlan.files.modulesToLoad)
                outputDirectories.from(cyclePlan.files.outputDirectories)
                declareInputs(cyclePlan.files, sources)
                wireExternalModules(cyclePlan.externalModuleIds, externalViews, nonOptedInArtifacts)
                generatorOptions.set(cyclePlan.generatorOptions)
                javaLevel.set(cyclePlan.javaLevel)

                dependsOn(cyclePlan.predecessors)
                if (cyclePlan.runsAfterBuildSolutionMakeTask) dependsOn(generateBuildScriptsTask)
                dependsOn(Callable { cyclePlan.bundledDependencyTasks(bundledDependencies) })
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
