package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.BundledDependency
import com.specificlanguages.mps.modelparser.ModuleDescriptor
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
 * declares the inputs and outputs of [generateBuildScriptsTask], which makes the build solutions as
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
    val sources = ModuleSources(
        objects,
        makeTasks.flatMap { it.cycle.modules + it.cycle.dependencies } +
                buildSolutionMakeTask.buildSolutions + buildSolutionMakeTask.dependencies,
    )
    generateBuildScriptsTask.configure {
        moduleSources.from(buildSolutionMakeTask.buildSolutions.map(sources::of))
        buildModuleDescriptors.from(buildSolutionMakeTask.buildModuleDescriptors)
        dependencySources.from(buildSolutionMakeTask.dependencies.map(sources::of))
        val outputs = buildSolutionMakeTask.buildSolutions.flatMap { it.allModules() }.map(::namedOutputDirectoriesOf)
        namedOutputDirectories.set(outputs.fold(emptyMap()) { result, named -> result + named })
        namedBuildScripts.set(buildSolutionMakeTask.buildScripts)
    }
    val taskByCycle = makeTasks.associate { makeTask ->
        makeTask.cycle to registerMakeTask(tasks, makeTask, sources, generateBuildScriptsTask, bundledDependencies)
    }
    for ((cycle, task) in taskByCycle) {
        task.configure { dependsOn(cycle.cyclesBefore.map(taskByCycle::getValue)) }
    }
    return taskByCycle.entries.groupBy({ it.key.buildName }, { it.value })
}

/**
 * Registers the [MakeModuleCycle] of [makeTask], with the inputs and outputs of its module cycle. The task runs after
 * [generateBuildScriptsTask] if the cycle loads modules that it makes, and after the tasks that resolve the
 * [bundledDependencies] whose destination is in the directory of a module that it loads or makes.
 */
private fun registerMakeTask(
    tasks: TaskContainer,
    makeTask: PlannedModuleCycleMakeTask,
    sources: ModuleSources,
    generateBuildScriptsTask: TaskProvider<MakeBuildSolutions>,
    bundledDependencies: Collection<BundledDependency>,
): TaskProvider<MakeModuleCycle> {
    val cycle = makeTask.cycle
    return tasks.register(makeTaskName(cycle), MakeModuleCycle::class.java) {
        group = MODULE_CYCLE_MAKE_TASK_GROUP
        description = "Generates and compiles ${cycle.modules.joinToString { it.name() }}."

        val dependencies = cycle.dependencies.distinct()
        moduleDescriptors.from(cycle.modules.map { it.file() })
        moduleSources.from(cycle.modules.map(sources::of))
        modulesToLoad.from(dependencies.map { it.file() })
        dependencySources.from(dependencies.map(sources::of))
        dependencyOutputs.from(dependencies.flatMap { it.allModules() }.flatMap(::outputDirectoriesOf))
        val outputs = cycle.modules.flatMap { it.allModules() }.map(::namedOutputDirectoriesOf)
        namedOutputDirectories.set(outputs.fold(emptyMap()) { result, named -> result + named })
        outputDirectories.from(outputs.flatMap { it.values })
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
 * A cache of the source files of [modules], so that make tasks that use the same module share its file collection. The
 * source files of a module are its model roots and Java libraries, without the directories that MPS writes.
 */
private class ModuleSources(private val objects: ObjectFactory, modules: List<ModuleDescriptor>) {
    private val outputDirectories =
        modules.flatMap { it.allModules() }.flatMap(::outputDirectoriesOf).map { it.toFile() }.toSet()
    private val byModule = mutableMapOf<String, FileCollection>()

    /** The source files of [module] and its generators. */
    fun of(module: ModuleDescriptor): FileCollection = byModule.getOrPut(module.id()) {
        val locations = module.allModules().flatMap { it.modelRootsAndLibraries() }.map { location ->
            if (location.fileName.toString().endsWith(".jar")) location.toFile() else tree(location.toFile())
        }
        objects.fileCollection().from(locations)
    }

    private fun tree(directory: File) =
        objects.fileTree().from(directory).apply {
            for (output in outputDirectories) {
                if (output != directory && output.startsWith(directory)) {
                    exclude(output.relativeTo(directory).invariantSeparatorsPath + "/**")
                }
            }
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
