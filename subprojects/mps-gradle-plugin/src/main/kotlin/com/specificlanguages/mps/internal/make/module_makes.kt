package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.BundledDependency
import org.gradle.api.Project
import org.gradle.api.Task
import org.gradle.api.services.BuildService
import org.gradle.api.services.BuildServiceParameters
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.TaskContainer
import org.gradle.api.tasks.TaskProvider
import java.util.concurrent.Callable

internal const val MODULE_MAKE_GROUP = "mps make"

/** The name of the task that makes [cycle]: `make_<module>`, or `make_<first module>_cycle` for several modules. */
internal fun moduleMakeTaskName(cycle: ModuleCycle): String =
    if (cycle.modules.size == 1) "make_${cycle.modules[0].name()}" else "make_${cycle.modules[0].name()}_cycle"

/**
 * Registers one [MpsModuleMake] task per make of [makes] and returns them by build name. A make whose modules need a
 * build solution runs after [generateBuildScriptsTask], which makes the build solutions. A make runs after the tasks
 * that resolve the [bundledDependencies] whose destination is in the directory of a module that it loads or makes.
 */
internal fun registerModuleMakes(
    tasks: TaskContainer,
    makes: List<PlannedMake>,
    generateBuildScriptsTask: TaskProvider<*>,
    bundledDependencies: Collection<BundledDependency>,
): Map<String, List<TaskProvider<MpsModuleMake>>> {
    val taskByCycle = makes.associate { make ->
        val cycle = make.cycle
        cycle to tasks.register(moduleMakeTaskName(cycle), MpsModuleMake::class.java) {
            group = MODULE_MAKE_GROUP
            description = "Generates and compiles ${cycle.modules.joinToString { it.name() }}."

            moduleDescriptors.from(cycle.modules.map { it.file() })
            modulesToLoad.from(cycle.dependencies.map { it.file() }.distinct())
            outputDirectories.from(cycle.modules.flatMap { it.allModules() }.flatMap(::outputDirectoriesOf))
            generatorOptions.set(make.generatorOptions)
            javaLevel.set(make.javaLevel)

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
    for ((cycle, task) in taskByCycle) {
        task.configure { dependsOn(cycle.cyclesBefore.map(taskByCycle::getValue)) }
    }
    return taskByCycle.entries.groupBy({ it.key.buildName }, { it.value })
}

/** Limits makes to one at a time across the build. */
internal abstract class MakeWorkerSlot : BuildService<BuildServiceParameters.None>

/**
 * Registers the build service that keeps makes to one at a time across the build. Tasks declare their use of it with
 * [usesService][Task.usesService] only: a project whose plugin classes come from another class loader than those of
 * the project that registered the service gets a provider of a service whose class differs from its own
 * [MakeWorkerSlot].
 */
internal fun registerMakeWorkerSlot(project: Project): Provider<out BuildService<*>> =
    project.gradle.sharedServices.registerIfAbsent("mpsMakeWorkerSlot", MakeWorkerSlot::class.java) {
        maxParallelUsages.set(1)
    }
