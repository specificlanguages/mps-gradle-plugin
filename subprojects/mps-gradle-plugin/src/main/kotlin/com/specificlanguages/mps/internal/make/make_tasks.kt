package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.BundledDependency
import com.specificlanguages.mps.MakeBuildSolutions
import com.specificlanguages.mps.MakeModuleCycle
import com.specificlanguages.mps.MakeTask
import org.gradle.api.Project
import org.gradle.api.file.FileCollection
import org.gradle.api.model.ObjectFactory
import org.gradle.api.Task
import org.gradle.api.services.BuildService
import org.gradle.api.services.BuildServiceParameters
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.TaskContainer
import org.gradle.api.tasks.TaskProvider
import java.io.File
import java.util.concurrent.Callable

internal const val MODULE_CYCLE_MAKE_TASK_GROUP = "mps make"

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
    val context = MakeTaskContext(
        makeTasks.flatMap { it.cycle.modules + it.cycle.dependencies } +
                buildSolutionMakeTask.buildSolutions + buildSolutionMakeTask.dependencies,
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
        dependsOn(Callable {
            bundledDependencies.filter { dependency ->
                val destination = dependency.destinationDir.orNull?.asFile ?: return@filter false
                moduleDirectories.any(destination::startsWith)
            }.map { it.resolveTask }
        })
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

    fun of(sources: ModuleSourceFiles): FileCollection = byModule.getOrPut(sources.moduleId) {
        objects.fileCollection().from(sources.locations.map { location ->
            when (location) {
                is SourceJar -> location.file
                is SourceDirectory -> objects.fileTree().from(location.file).apply {
                    location.excludes.forEach { exclude(it) }
                }
            }
        })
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
