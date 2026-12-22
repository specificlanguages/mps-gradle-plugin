package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.BundledDependency
import com.specificlanguages.mps.MakeBuildSolutions
import com.specificlanguages.mps.MakeModuleCycle
import com.specificlanguages.mps.MakeModulesSeparatelyOptIn
import com.specificlanguages.mps.MakeTask
import com.specificlanguages.mps.MpsBuild
import com.specificlanguages.mps.MpsExtension
import com.specificlanguages.mps.deps.ModuleId
import com.specificlanguages.mps.internal.ConfigurationNames
import com.specificlanguages.mps.internal.MpsLibraries
import com.specificlanguages.mps.internal.isModuleDescriptor
import com.specificlanguages.mps.internal.mustRunAfterCleanTasks
import java.io.File
import java.util.concurrent.Callable
import org.gradle.api.DomainObjectCollection
import org.gradle.api.GradleException
import org.gradle.api.NamedDomainObjectProvider
import org.gradle.api.Project
import org.gradle.api.artifacts.Configuration
import org.gradle.api.file.FileCollection
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.Provider
import org.gradle.api.services.BuildService
import org.gradle.api.services.BuildServiceParameters
import org.gradle.api.tasks.TaskContainer
import org.gradle.api.tasks.TaskProvider
import org.gradle.language.base.plugins.LifecycleBasePlugin

internal const val MODULE_CYCLE_MAKE_TASK_GROUP = "mps make"

/**
 * Registers the make tasks (`generateBuildScripts` and, when opted in, `make_<module>` tasks) and the module deps tasks
 * (`updateModuleDeps` and `checkModuleDeps`).
 */
internal fun Project.configureMakeTasks(
    plan: Provider<MakeTaskPlan>,
    mps: MpsExtension,
    optIn: MakeModulesSeparatelyOptIn,
    libraries: MpsLibraries,
    mpsDistribution: FileCollection,
    moduleDepsReader: ModuleDepsReader,
    discoveredMpsProjects: Set<File>,
): TaskProvider<MakeBuildSolutions> {
    val workerConfiguration = registerWorkerConfiguration()
    val executeGeneratorsConfiguration = registerExecuteGeneratorsConfiguration()
    configureMakeTaskDefaults(mps, libraries, workerConfiguration)
    registerModuleDepsTasks(mps, libraries, workerConfiguration, discoveredMpsProjects)
    val externalViews = ExternalModuleViews(libraries)
    val generateBuildScriptsTask =
        registerGenerateBuildScriptsTask(
            mps.builds,
            optIn,
            libraries,
            plan,
            workerConfiguration,
            executeGeneratorsConfiguration,
            moduleDepsReader,
        )
    configureModuleCycleMakeTasks(
        mps.builds,
        optIn,
        libraries,
        plan,
        generateBuildScriptsTask,
        mps.bundledDependencies,
        externalViews,
        moduleDepsReader,
    )
    optIn.whenRequested {
        generateBuildScriptsTask.configure {
            dependencySources.from(libraries.optedInGradleProjectDependencyBuildSolutions)
        }
        tasks.withType(MakeTask::class.java).configureEach {
            this.mpsDistribution.from(mpsDistribution)
        }
    }
    return generateBuildScriptsTask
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

private fun Project.configureMakeTaskDefaults(
    mps: MpsExtension,
    libraries: MpsLibraries,
    mpsMakeWorkerConfiguration: NamedDomainObjectProvider<Configuration>,
) {
    val makeWorkerSlot = registerMakeWorkerSlot(project)
    tasks.withType(MakeTask::class.java).configureEach {
        mustRunAfterCleanTasks()
        usesService(makeWorkerSlot)
        mpsHome.set(mps.mpsHome)
        // Each external library directory is an artifact root, which the make worker searches recursively for modules.
        artifactRoots.from(libraries.externalLibraryDirectories)
        pathVariables.set(mps.pathVariables)
        workerClasspath.from(workerCodeLocation(), mpsMakeWorkerConfiguration)
        javaLauncher.convention(mps.javaLauncher)
        maxHeapSize.convention("2g")
        workerDirectory.convention(layout.buildDirectory.dir("tmp/mpsMakeWorker"))
        extraOutputPathsByModule.convention(emptyMap())
    }
}

private fun Project.registerGenerateBuildScriptsTask(
    mpsBuilds: DomainObjectCollection<MpsBuild>,
    optIn: MakeModulesSeparatelyOptIn,
    libraries: MpsLibraries,
    plan: Provider<MakeTaskPlan>,
    workerConfiguration: NamedDomainObjectProvider<Configuration>,
    executeGeneratorsConfiguration: NamedDomainObjectProvider<Configuration>,
    moduleDepsReader: ModuleDepsReader,
): TaskProvider<MakeBuildSolutions> {
    val generateBuildScriptsTask =
        tasks.register("generateBuildScripts", MakeBuildSolutions::class.java) {
            group = LifecycleBasePlugin.BUILD_GROUP
            description = "Generates the Ant build scripts of all MPS builds by making their build solutions."

            dependsOn(libraries.setupTask)
            useExecuteGenerators.convention(providers.provider { !optIn.requested })
            generateBackendClasspath.from(
                providers.provider { if (optIn.requested) emptyList<Any>() else listOf(executeGeneratorsConfiguration) }
            )
            workerClasspath.setFrom(
                providers.provider {
                    if (optIn.requested) listOf(workerCodeLocation(), workerConfiguration) else emptyList()
                }
            )
            environment.putAll(providers.environmentVariablesPrefixedBy(""))
            buildSolutionDescriptorsByProject.putAll(
                providers.provider {
                    mpsBuilds.groupBy({ it.mpsProjectDirectory.get() }, { it.buildSolutionDescriptor.get() })
                }
            )
            missingDepsFiles.convention(
                providers.provider {
                    val planMissing = if (optIn.requested) plan.get().missingDepsFiles else emptyList()
                    (moduleDepsReader.missingDepsFiles + planMissing).distinct()
                }
            )
            outputs.upToDateWhen { missingDepsFiles.get().isEmpty() }

            // Opted-in properties stay empty in non-opted-in Gradle projects so they never read .deps.json files.
            moduleIds.set(
                providers.provider {
                    if (optIn.requested) plan.get().buildSolutionPlan.moduleIds.map { it.value() } else emptyList()
                }
            )
            externalModuleIds.convention(emptyList())
            modulesToLoad.from(optedInModulesToLoad(optIn, plan, libraries))
            outputDirectories.from(
                providers.provider {
                    if (optIn.requested) plan.get().buildSolutionPlan.files.outputDirectories else emptyList()
                }
            )
            if (!optIn.requested) {
                doNotTrackState(
                    "Using execute-generators; Ant build scripts are tracked only after mps.makeModulesSeparately()"
                )
            }
        }

    mpsBuilds.configureEach {
        antTasks().forEach { it.configure { dependsOn(generateBuildScriptsTask) } }
    }

    return generateBuildScriptsTask
}

private fun Project.optedInModulesToLoad(
    optIn: MakeModulesSeparatelyOptIn,
    plan: Provider<MakeTaskPlan>,
    libraries: MpsLibraries,
): Provider<List<Any>> = providers.provider {
    if (!optIn.requested) {
        emptyList()
    } else {
        val files = plan.get().buildSolutionPlan.files
        if (files.modulesToLoad.isEmpty()) {
            emptyList()
        } else {
            listOf(
                files.modulesToLoad,
                libraries.optedInGradleProjectDependencyBuildSolutions.map { other ->
                    other.filter(::isModuleDescriptor)
                },
            )
        }
    }
}

private fun Project.configureModuleCycleMakeTasks(
    mpsBuilds: DomainObjectCollection<MpsBuild>,
    optIn: MakeModulesSeparatelyOptIn,
    libraries: MpsLibraries,
    plan: Provider<MakeTaskPlan>,
    generateBuildScriptsTask: TaskProvider<MakeBuildSolutions>,
    bundledDependencies: Collection<BundledDependency>,
    externalViews: ExternalModuleViews,
    moduleDepsReader: ModuleDepsReader,
) {
    var makeTasksByBuild = emptyMap<String, List<TaskProvider<MakeModuleCycle>>>()
    mpsBuilds.whenObjectAdded {
        if (optIn.isLocked) {
            throw GradleException("MPS build $name cannot be created after mps.makeModulesSeparately() was called.")
        }
    }
    optIn.whenRequested {
        val resolvedPlan = plan.get()
        val missing = (moduleDepsReader.missingDepsFiles + resolvedPlan.missingDepsFiles).distinct()
        if (missing.isEmpty()) {
            makeTasksByBuild =
                registerMakeTasks(
                    tasks,
                    objects,
                    libraries,
                    resolvedPlan,
                    generateBuildScriptsTask,
                    bundledDependencies,
                    externalViews,
                )
        } else {
            generateBuildScriptsTask.configure {
                useExecuteGenerators.set(false)
                missingDepsFiles.set(missing)
            }
        }
    }

    mpsBuilds.configureEach {
        val build = this
        generateTask.configure {
            dependsOn(
                Callable {
                    if (optIn.requested) {
                        makeTasksByBuild[build.name].orEmpty() + generateBuildScriptsTask
                    } else {
                        listOf(build.antGenerateTask)
                    }
                }
            )
        }
    }
}

private fun registerMakeTasks(
    tasks: TaskContainer,
    objects: ObjectFactory,
    libraries: MpsLibraries,
    plan: MakeTaskPlan,
    generateBuildScriptsTask: TaskProvider<MakeBuildSolutions>,
    bundledDependencies: Collection<BundledDependency>,
    externalViews: ExternalModuleViews,
): Map<String, List<TaskProvider<MakeModuleCycle>>> {
    val sources = SourceFileCollections(objects)
    val nonOptedInArtifacts = libraries.nonOptedInGradleProjectDependencyArtifactsDirectories
    val buildSolutionPlan = plan.buildSolutionPlan
    val buildSolutionFiles = buildSolutionPlan.files
    generateBuildScriptsTask.configure {
        useExecuteGenerators.set(false)
        dependsOn(libraries.optedInGradleProjectDependencyBuildSolutions)
        listedModuleDescriptors.from(buildSolutionFiles.listedModuleDescriptors)
        antBuildScripts.from(buildSolutionFiles.antBuildScripts)
        extraOutputPathsByModule.set(buildSolutionPlan.extraOutputPathsByModule.mapKeys { (id, _) -> id.value() })
        declareInputs(buildSolutionFiles, sources)
        wireExternalModules(buildSolutionPlan.externalModuleIds, externalViews, nonOptedInArtifacts)
    }
    val registered =
        plan.moduleCyclePlans.map { cyclePlan ->
            cyclePlan to
                tasks.register(cyclePlan.gradleTaskName, MakeModuleCycle::class.java) {
                    group = MODULE_CYCLE_MAKE_TASK_GROUP
                    description = "Generates and compiles ${cyclePlan.moduleNames.joinToString()}."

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

private fun MakeTask.wireExternalModules(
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

private fun MakeTask.declareInputs(files: MakeTaskFiles, sources: SourceFileCollections) {
    moduleSources.from(files.moduleSources.map(sources::of))
    dependencySources.from(files.dependencySources.map(sources::of))
    dependencyOutputs.from(files.dependencyOutputs)
}

private class SourceFileCollections(private val objects: ObjectFactory) {
    private val byModule = mutableMapOf<ModuleId, FileCollection>()

    fun of(sources: ModuleSourceFiles): FileCollection =
        byModule.getOrPut(sources.moduleId) {
            objects
                .fileCollection()
                .from(
                    sources.locations.map { location ->
                        if (location.name.endsWith(".jar")) location else objects.fileTree().from(location)
                    }
                )
        }
}

/** Caps concurrent make tasks across the Gradle build to the resolved worker parallelism limit. */
internal abstract class MakeWorkerSlot : BuildService<BuildServiceParameters.None>

internal fun registerMakeWorkerSlot(project: Project): Provider<out BuildService<*>> {
    val resolved = resolveMaxParallelMakeTasks(project)
    return project.gradle.sharedServices.registerIfAbsent("mpsMakeWorkerSlot", MakeWorkerSlot::class.java) {
        maxParallelUsages.set(resolved.value)
        project.logger.info("MPS make task parallelism cap set to {} ({}).", resolved.value, resolved.reason)
    }
}
