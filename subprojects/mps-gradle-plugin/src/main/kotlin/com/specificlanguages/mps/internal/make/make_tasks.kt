package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.BundledDependency
import com.specificlanguages.mps.MakeBuildSolutions
import com.specificlanguages.mps.MakeModuleCycle
import com.specificlanguages.mps.MakeModulesSeparatelyOptIn
import com.specificlanguages.mps.MakeTask
import com.specificlanguages.mps.MpsBuild
import com.specificlanguages.mps.MpsExtension
import com.specificlanguages.mps.internal.ConfigurationNames
import com.specificlanguages.mps.internal.MpsLibraries
import com.specificlanguages.mps.internal.isModuleDescriptor
import com.specificlanguages.mps.internal.mustRunAfterCleanTasks
import com.specificlanguages.mps.modelparser.ModuleId
import java.util.concurrent.Callable
import org.gradle.api.DomainObjectCollection
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.Task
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
 * Registers the make tasks of the Gradle project: `generateBuildScripts`, which makes the build solutions of the MPS
 * builds and so generates the Ant build scripts that their Ant tasks run, and, once the Gradle project opts in with
 * [MpsExtension.makeModulesSeparately], the module cycle make tasks of the MPS builds, which `generate<Name>` then
 * depends on instead of `antGenerate<Name>`. The make tasks and their files come from [plan]. Every make task loads the
 * external [libraries] and uses the MPS of [mps], which [mpsDistribution] identifies.
 *
 * Returns the provider of the `generateBuildScripts` task.
 */
internal fun Project.configureMakeTasks(
    plan: Provider<MakeTaskPlan>,
    mps: MpsExtension,
    optIn: MakeModulesSeparatelyOptIn,
    libraries: MpsLibraries,
    mpsDistribution: FileCollection,
): TaskProvider<MakeBuildSolutions> {
    configureMakeTaskDefaults(mps, libraries)
    val externalViews = ExternalModuleViews(libraries)
    val generateBuildScriptsTask = registerGenerateBuildScriptsTask(mps.builds, optIn, libraries, plan, externalViews)
    configureModuleCycleMakeTasks(
        mps.builds,
        optIn,
        libraries,
        plan,
        generateBuildScriptsTask,
        mps.bundledDependencies,
        externalViews,
    )
    optIn.whenRequested {
        generateBuildScriptsTask.configure {
            // Loaded as source modules from opted-in Gradle project dependencies, so their models are inputs too;
            // non-opted-in Gradle project dependencies are loaded from their packaged artifacts directories instead.
            dependencySources.from(libraries.optedInGradleProjectDependencyBuildSolutions)
        }
        tasks.withType(MakeTask::class.java).configureEach {
            dependsOn(libraries.resolveTask)
            this.mpsDistribution.from(mpsDistribution)
        }
    }
    return generateBuildScriptsTask
}

private fun Project.configureMakeTaskDefaults(mps: MpsExtension, libraries: MpsLibraries) {
    val mpsMakeWorkerConfiguration =
        configurations.register(ConfigurationNames.MPS_MAKE_WORKER) {
            isCanBeConsumed = false
            isTransitive = false

            defaultDependencies {
                add(project.dependencies.create(DEFAULT_PROJECT_LOADER_DEPENDENCY))
            }
        }

    val makeWorkerSlot = registerMakeWorkerSlot(project)
    tasks.withType(MakeTask::class.java).configureEach {
        mustRunAfterCleanTasks()
        usesService(makeWorkerSlot)
        mpsHome.set(mps.mpsHome)
        // The external libraries directory is one artifact root, which the make worker searches recursively for
        // modules.
        artifactRoots.from(libraries.externalLibrariesDirectory)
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
    externalViews: ExternalModuleViews,
): TaskProvider<MakeBuildSolutions> {
    val generateBuildScriptsTask =
        tasks.register("generateBuildScripts", MakeBuildSolutions::class.java) {
            group = LifecycleBasePlugin.BUILD_GROUP
            description = "Generates the Ant build scripts of all MPS builds by making their build solutions."

            val otherProjects =
                providers
                    .provider {
                        if (optIn.requested) libraries.optedInGradleProjectDependencyBuildSolutions
                        else libraries.gradleProjectDependencyBuildSolutions
                    }
                    .flatMap { it }
            dependsOn(libraries.setupTask, otherProjects)

            val buildSolutionPlan = plan.map { it.buildSolutionPlan }
            val files = buildSolutionPlan.map { it.files }
            moduleIds.set(buildSolutionPlan.map { it.moduleIds.map { id -> id.value() } })
            modulesToLoad.from(
                files.map { it.modulesToLoad },
                otherProjects.zip(files) { other, buildSolutionFiles ->
                    if (buildSolutionFiles.modulesToLoad.isEmpty()) emptyList() else other.filter(::isModuleDescriptor)
                },
                buildSolutionPlan.map { buildSolution ->
                    if (optIn.requested) emptyList<Any>()
                    else
                        objects.fileCollection().from(buildSolution.externalModuleIds.map(externalViews::descriptorsOf))
                },
            )
            if (!optIn.requested) {
                doNotTrackState("The Ant build scripts are declared only after mps.makeModulesSeparately()")
            }
            outputDirectories.from(files.map { it.outputDirectories })
        }

    mpsBuilds.configureEach {
        antTasks().forEach { it.configure { dependsOn(generateBuildScriptsTask) } }
    }

    return generateBuildScriptsTask
}

/**
 * Registers the module cycle make tasks of the MPS builds once the Gradle project opts in with
 * [MpsExtension.makeModulesSeparately], declares the Ant build scripts and source inputs of `generateBuildScripts`, and
 * makes `generate<Name>` depend on the make tasks instead of on `antGenerate<Name>`.
 */
private fun Project.configureModuleCycleMakeTasks(
    mpsBuilds: DomainObjectCollection<MpsBuild>,
    optIn: MakeModulesSeparatelyOptIn,
    libraries: MpsLibraries,
    plan: Provider<MakeTaskPlan>,
    generateBuildScriptsTask: TaskProvider<MakeBuildSolutions>,
    bundledDependencies: Collection<BundledDependency>,
    externalViews: ExternalModuleViews,
) {
    var makeTasksByBuild = emptyMap<String, List<TaskProvider<MakeModuleCycle>>>()
    mpsBuilds.whenObjectAdded {
        if (optIn.isLocked) {
            throw GradleException("MPS build $name cannot be created after mps.makeModulesSeparately() was called.")
        }
    }
    optIn.whenRequested {
        makeTasksByBuild =
            registerMakeTasks(
                tasks,
                objects,
                libraries,
                plan.get(),
                generateBuildScriptsTask,
                bundledDependencies,
                externalViews,
            )
    }

    mpsBuilds.configureEach {
        val build = this
        generateTask.configure {
            dependsOn(
                Callable {
                    if (optIn.requested) {
                        // The build solutions are made by generateBuildScripts.
                        makeTasksByBuild[build.name].orEmpty() + generateBuildScriptsTask
                    } else {
                        listOf(build.antGenerateTask)
                    }
                }
            )
        }
    }
}

/**
 * Registers one [MakeModuleCycle] for each module cycle make task of [plan] and returns them by build name, and
 * declares the Ant build scripts and source inputs of [generateBuildScriptsTask], the build solution make task of
 * [plan]. A make task runs after the tasks that resolve the [bundledDependencies] whose destination is in the directory
 * of a module that it makes or loads.
 */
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
        listedModuleDescriptors.from(buildSolutionFiles.listedModuleDescriptors)
        antBuildScripts.from(buildSolutionFiles.antBuildScripts)
        extraOutputPathsByModule.set(buildSolutionPlan.extraOutputPathsByModule.mapKeys { (id, _) -> id.value() })
        declareInputs(buildSolutionFiles, sources)
        wireExternalModules(buildSolutionPlan.externalModuleIds, externalViews, nonOptedInArtifacts)
    }
    val registered =
        plan.moduleCyclePlans.map { plan ->
            plan to
                tasks.register(plan.gradleTaskName, MakeModuleCycle::class.java) {
                    group = MODULE_CYCLE_MAKE_TASK_GROUP
                    description = "Generates and compiles ${plan.moduleNames.joinToString()}."

                    moduleIds.set(plan.moduleIds.map { it.value() })
                    extraOutputPathsByModule.set(plan.extraOutputPathsByModule.mapKeys { (id, _) -> id.value() })
                    modulesToLoad.from(plan.files.modulesToLoad)
                    outputDirectories.from(plan.files.outputDirectories)
                    declareInputs(plan.files, sources)
                    wireExternalModules(plan.externalModuleIds, externalViews, nonOptedInArtifacts)
                    generatorOptions.set(plan.generatorOptions)
                    javaLevel.set(plan.javaLevel)

                    dependsOn(plan.predecessors)
                    if (plan.runsAfterBuildSolutionMakeTask) dependsOn(generateBuildScriptsTask)
                    dependsOn(Callable { plan.bundledDependencyTasks(bundledDependencies) })
                }
        }
    return registered.groupBy({ it.first.mpsBuildName }, { it.second })
}

/**
 * Wires external modules in the generation closure of a make task: sets [MakeTask.externalModuleIds], loads opted-in
 * Gradle project dependency modules through [externalViews], and adds [nonOptedInArtifacts] to [MakeTask.artifactRoots]
 * when [externalIds] is non-empty.
 */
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

/** Cached per-module artifact views of external modules, split into descriptors and everything else. */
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

/** Declares the source inputs of [files] and the outputs of the modules that the make task loads. */
private fun MakeTask.declareInputs(files: MakeTaskFiles, sources: SourceFileCollections) {
    moduleSources.from(files.moduleSources.map(sources::of))
    dependencySources.from(files.dependencySources.map(sources::of))
    dependencyOutputs.from(files.dependencyOutputs)
}

/** File collections of [ModuleSourceFiles], one per module, so that make tasks that use the same module share it. */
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

/**
 * Registers the build service that caps concurrent make tasks across the Gradle build. Tasks declare their use of it
 * with [usesService][Task.usesService] only: a project whose plugin classes come from another class loader than those
 * of the project that registered the service gets a provider of a service whose class differs from its own
 * [MakeWorkerSlot].
 */
internal fun registerMakeWorkerSlot(project: Project): Provider<out BuildService<*>> {
    val resolved = resolveMaxParallelMakeTasks(project)
    return project.gradle.sharedServices.registerIfAbsent("mpsMakeWorkerSlot", MakeWorkerSlot::class.java) {
        maxParallelUsages.set(resolved.value)
        project.logger.info("MPS make task parallelism cap set to {} ({}).", resolved.value, resolved.reason)
    }
}
