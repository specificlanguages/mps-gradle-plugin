package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.BundledDependency
import com.specificlanguages.mps.MakeBuildSolutions
import com.specificlanguages.mps.MakeModuleCycle
import com.specificlanguages.mps.MakeModulesSeparatelyOptIn
import com.specificlanguages.mps.MakeTask
import com.specificlanguages.mps.MpsBuild
import com.specificlanguages.mps.MpsDefaultsExtension
import com.specificlanguages.mps.internal.ConfigurationNames
import com.specificlanguages.mps.internal.MpsLibraries
import com.specificlanguages.mps.internal.buildSolutionDescriptors
import com.specificlanguages.mps.internal.isModuleDescriptor
import com.specificlanguages.mps.internal.mustRunAfterCleanTasks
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
 * Registers the make tasks of the Gradle project: `generateBuildScripts`, which makes the build solutions of
 * [mpsBuilds] and so generates the Ant build scripts that their Ant tasks run, and, once the Gradle project opts in
 * with [MpsDefaultsExtension.makeModulesSeparately], the module cycle make tasks of the MPS builds, which
 * `generate<Name>` then depends on instead of `antGenerate<Name>`. Every make task loads the external [libraries] and
 * uses the MPS of [mpsDefaults], which [mpsDistribution] identifies. Planning the module cycle make tasks takes the MPS
 * build projects from [mpsBuildProjects], which [moduleGraph] has read from too.
 */
internal fun Project.configureMakeTasks(
    mpsBuilds: DomainObjectCollection<MpsBuild>,
    moduleGraph: Provider<ModuleGraph>,
    mpsBuildProjects: MpsBuildProjects,
    mpsDefaults: MpsDefaultsExtension,
    optIn: MakeModulesSeparatelyOptIn,
    libraries: MpsLibraries,
    bundledDependencies: Collection<BundledDependency>,
    mpsDistribution: FileCollection,
) {
    configureMakeTaskDefaults(mpsDefaults, libraries)
    val generateBuildScriptsTask = registerGenerateBuildScriptsTask(mpsBuilds, optIn, libraries, moduleGraph)
    configureModuleCycleMakeTasks(
        mpsBuilds,
        optIn,
        moduleGraph,
        mpsBuildProjects,
        generateBuildScriptsTask,
        bundledDependencies,
    )
    optIn.whenRequested {
        generateBuildScriptsTask.configure {
            // Loaded as source modules, so their models are inputs too.
            dependencySources.from(libraries.gradleProjectDependencyBuildSolutions)
        }
        tasks.withType(MakeTask::class.java).configureEach {
            dependsOn(libraries.resolveTask)
            this.mpsDistribution.from(mpsDistribution)
        }
    }
}

private fun Project.configureMakeTaskDefaults(mpsDefaults: MpsDefaultsExtension, libraries: MpsLibraries) {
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
        mpsHome.set(mpsDefaults.mpsHome)
        // The library directory is one artifact root, which the make worker searches recursively for modules.
        artifactRoots.from(libraries.libraryDirectory)
        pathVariables.set(mpsDefaults.pathVariables)
        workerClasspath.from(workerCodeLocation(), mpsMakeWorkerConfiguration)
        javaLauncher.convention(mpsDefaults.javaLauncher)
        maxHeapSize.convention("2g")
        workerDirectory.convention(layout.buildDirectory.dir("tmp/mpsMakeWorker"))
    }
}

private fun Project.registerGenerateBuildScriptsTask(
    mpsBuilds: DomainObjectCollection<MpsBuild>,
    optIn: MakeModulesSeparatelyOptIn,
    libraries: MpsLibraries,
    moduleGraph: Provider<ModuleGraph>,
): TaskProvider<MakeBuildSolutions> {
    val generateBuildScriptsTask =
        tasks.register("generateBuildScripts", MakeBuildSolutions::class.java) {
            group = LifecycleBasePlugin.BUILD_GROUP
            description = "Generates the Ant build scripts of all MPS builds by making their build solutions."

            val otherProjects = libraries.gradleProjectDependencyBuildSolutions
            dependsOn(libraries.setupTask, otherProjects)
            if (!optIn.requested) {
                doNotTrackState("The Ant build scripts are declared only after mpsDefaults.makeModulesSeparately()")
            }

            val buildSolutions = provider { buildSolutionDescriptors(mpsBuilds) }
            buildSolutionDescriptors.from(buildSolutions)
            modulesToLoad.from(
                moduleGraph.zip(buildSolutions) { graph, files ->
                    graph.generationClosure(graph.modulesOf(files)).files
                },
                otherProjects.map { it.filter(::isModuleDescriptor) },
            )
            outputDirectories.from(
                moduleGraph.zip(buildSolutions) { graph, files ->
                    outputDirectoriesOf(graph.modulesOf(files))
                }
            )
        }

    mpsBuilds.configureEach {
        antTasks().forEach { it.configure { dependsOn(generateBuildScriptsTask) } }
    }

    return generateBuildScriptsTask
}

/**
 * Registers the module cycle make tasks of the MPS builds once the Gradle project opts in with
 * [MpsDefaultsExtension.makeModulesSeparately], declares the Ant build scripts and source inputs of
 * `generateBuildScripts` that come from the modules of the Gradle project, and makes `generate<Name>` depend on the
 * make tasks instead of on `antGenerate<Name>`.
 */
private fun Project.configureModuleCycleMakeTasks(
    mpsBuilds: DomainObjectCollection<MpsBuild>,
    optIn: MakeModulesSeparatelyOptIn,
    moduleGraph: Provider<ModuleGraph>,
    mpsBuildProjects: MpsBuildProjects,
    generateBuildScriptsTask: TaskProvider<MakeBuildSolutions>,
    bundledDependencies: Collection<BundledDependency>,
) {
    var makeTasksByBuild = emptyMap<String, List<TaskProvider<MakeModuleCycle>>>()
    optIn.whenRequested {
        mpsBuilds.whenObjectAdded {
            throw GradleException(
                "MPS build $name cannot be created after mpsDefaults.makeModulesSeparately() was called."
            )
        }
        val builds = resolvedMpsBuilds(mpsBuilds)
        val buildSolutions = buildSolutionDescriptors(mpsBuilds)
        val graph = moduleGraph.get()
        val makeTasks = planModuleCycleMakeTasks(builds, buildSolutions, graph, mpsBuildProjects)
        val buildSolutionMakeTask = planBuildSolutionMakeTask(buildSolutions, graph, mpsBuildProjects)
        makeTasksByBuild =
            registerMakeTasks(
                tasks,
                objects,
                makeTasks,
                buildSolutionMakeTask,
                generateBuildScriptsTask,
                bundledDependencies,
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

/** The name of the task that makes [cycle]: `make_<module>`, or `make_<first module>_cycle` for several modules. */
internal fun makeTaskName(cycle: ModuleCycle): String =
    if (cycle.modules.size == 1) "make_${cycle.modules[0].name()}" else "make_${cycle.modules[0].name()}_cycle"

/**
 * Registers one [MakeModuleCycle] for each of [makeTasks] (see [registerMakeTask]) and returns them by build name, and
 * declares the Ant build scripts and source inputs of [generateBuildScriptsTask], which makes the build solutions as
 * [buildSolutionMakeTask] plans.
 */
internal fun registerMakeTasks(
    tasks: TaskContainer,
    objects: ObjectFactory,
    makeTasks: List<PlannedModuleCycleMakeTask>,
    buildSolutionMakeTask: PlannedBuildSolutionMakeTask,
    generateBuildScriptsTask: TaskProvider<MakeBuildSolutions>,
    bundledDependencies: Collection<BundledDependency>,
): Map<String, List<TaskProvider<MakeModuleCycle>>> {
    val context =
        MakeTaskContext(
            buildList {
                makeTasks.flatMapTo(this) { it.cycle.modules + it.cycle.dependencies }
                addAll(buildSolutionMakeTask.buildSolutions)
                addAll(buildSolutionMakeTask.dependencies)
            }
        )
    val sources = SourceFileCollections(objects)
    generateBuildScriptsTask.configure {
        declare(makeTaskFiles(buildSolutionMakeTask, context), sources)
    }
    val taskByCycle = makeTasks.associate { makeTask ->
        val files = makeTaskFiles(makeTask, context)
        makeTask.cycle to
            registerMakeTask(tasks, makeTask, files, sources, generateBuildScriptsTask, bundledDependencies)
    }
    for ((cycle, task) in taskByCycle) {
        task.configure { dependsOn(cycle.cyclesBefore.map(taskByCycle::getValue)) }
    }
    return taskByCycle.entries.groupBy({ it.key.buildName }, { it.value })
}

/**
 * Registers the [MakeModuleCycle] of [makeTask], which reads and writes [files]. The task runs after
 * [generateBuildScriptsTask] if the cycle loads modules that it makes, and after the tasks that resolve the
 * [bundledDependencies] whose destination is in the directory of a module that it loads or makes.
 */
private fun registerMakeTask(
    tasks: TaskContainer,
    makeTask: PlannedModuleCycleMakeTask,
    files: MakeTaskFiles,
    sources: SourceFileCollections,
    generateBuildScriptsTask: TaskProvider<MakeBuildSolutions>,
    bundledDependencies: Collection<BundledDependency>,
): TaskProvider<MakeModuleCycle> {
    val cycle = makeTask.cycle
    return tasks.register(makeTaskName(cycle), MakeModuleCycle::class.java) {
        group = MODULE_CYCLE_MAKE_TASK_GROUP
        description = "Generates and compiles ${cycle.modules.joinToString { it.name() }}."

        declare(files, sources)
        generatorOptions.set(makeTask.generatorOptions)
        javaLevel.set(makeTask.javaLevel)

        if (cycle.loadsModulesMadeElsewhere) dependsOn(generateBuildScriptsTask)
        val moduleDirectories = (cycle.modules + cycle.dependencies).map { it.moduleDirectory().toFile() }
        dependsOn(
            Callable {
                bundledDependencies
                    .filter { dependency ->
                        val destination = dependency.destinationDir.orNull?.asFile ?: return@filter false
                        moduleDirectories.any(destination::startsWith)
                    }
                    .map { it.resolveTask }
            }
        )
    }
}

/**
 * Declares [files] as the inputs and outputs of the make task. Of the build solution make task, it declares neither
 * [MakeTaskFiles.moduleDescriptors] nor [MakeTaskFiles.modulesToLoad] nor [MakeTaskFiles.outputDirectories]: the plugin
 * declares those from the builds in every project, also in those that don't make modules separately.
 */
private fun MakeTask.declare(files: MakeTaskFiles, sources: SourceFileCollections) {
    when (this) {
        is MakeModuleCycle -> {
            moduleDescriptors.from(files.moduleDescriptors)
            modulesToLoad.from(files.modulesToLoad)
            outputDirectories.from(files.outputDirectories)
        }
        is MakeBuildSolutions -> {
            buildModuleDescriptors.from(files.buildModuleDescriptors)
            antBuildScripts.from(files.antBuildScripts)
        }
    }
    moduleSources.from(files.moduleSources.map(sources::of))
    dependencySources.from(files.dependencySources.map(sources::of))
    dependencyOutputs.from(files.dependencyOutputs)
}

/** File collections of [ModuleSourceFiles], one per module, so that make tasks that use the same module share it. */
private class SourceFileCollections(private val objects: ObjectFactory) {
    private val byModule = mutableMapOf<String, FileCollection>()

    fun of(sources: ModuleSourceFiles): FileCollection =
        byModule.getOrPut(sources.moduleId) {
            objects
                .fileCollection()
                .from(
                    sources.locations.map { location ->
                        when (location) {
                            is SourceJar -> location.file
                            is SourceDirectory ->
                                objects.fileTree().from(location.file).apply {
                                    location.excludes.forEach { exclude(it) }
                                }
                        }
                    }
                )
        }
}

/** Lets one make task at a time run across the build. */
internal abstract class MakeWorkerSlot : BuildService<BuildServiceParameters.None>

/**
 * Registers the build service that lets one make task at a time run across the build. Tasks declare their use of it
 * with [usesService][Task.usesService] only: a project whose plugin classes come from another class loader than those
 * of the project that registered the service gets a provider of a service whose class differs from its own
 * [MakeWorkerSlot].
 */
internal fun registerMakeWorkerSlot(project: Project): Provider<out BuildService<*>> =
    project.gradle.sharedServices.registerIfAbsent("mpsMakeWorkerSlot", MakeWorkerSlot::class.java) {
        maxParallelUsages.set(1)
    }
