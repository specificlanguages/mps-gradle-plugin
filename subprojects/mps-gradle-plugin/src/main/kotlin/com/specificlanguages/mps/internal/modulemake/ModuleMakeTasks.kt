package com.specificlanguages.mps.internal.modulemake

import com.specificlanguages.mps.BundledDependency
import com.specificlanguages.mps.MpsDefaultsExtension
import com.specificlanguages.mps.internal.worker.protocol.GeneratorOptions
import org.gradle.api.NamedDomainObjectProvider
import org.gradle.api.Project
import org.gradle.api.artifacts.Configuration
import org.gradle.api.artifacts.ResolvableConfiguration
import org.gradle.api.artifacts.component.ProjectComponentIdentifier
import org.gradle.api.artifacts.type.ArtifactTypeDefinition
import org.gradle.api.file.FileCollection
import org.gradle.api.plugins.BasePlugin
import org.gradle.api.tasks.Sync
import org.gradle.api.tasks.TaskProvider
import java.util.concurrent.Callable

internal const val MODULE_MAKE_GROUP = "mps make"
private const val CLEAN_MPS_GENERATED_TASK_NAME = "cleanMpsGenerated"

/** Default worker heap, matching the `-Xmx2024m` that MPS-generated Ant scripts pass to their `generate` task. */
private const val DEFAULT_WORKER_MAX_HEAP = "2g"

/** Name of the task that makes this cycle: `make_<module>`, or `make_<first module>_cycle` for several modules. */
internal val ModuleCycle.taskName: String
    get() = if (targets.size == 1) "make_${targets[0].name}" else "make_${targets[0].name}_cycle"

/** What module make tasks of a project are configured with, besides their plan. */
internal class ModuleMakeTaskSettings(
    val mpsDefaults: MpsDefaultsExtension,
    val bundledDependencies: Collection<BundledDependency>,
    val resolveMpsLibraries: TaskProvider<Sync>,
    val mpsLibraries: NamedDomainObjectProvider<ResolvableConfiguration>,
    val workerConfiguration: NamedDomainObjectProvider<Configuration>,
)

/** The module make tasks registered for a project. */
internal class ModuleMakeTasks(
    /** Makes of the modules that each build lists, by build name. */
    val byBuild: Map<String, List<TaskProvider<MpsModuleMake>>>,
    /** The make of each module, by module UUID. */
    val byModule: Map<String, TaskProvider<MpsModuleMake>>,
)

/** Configures what all [MpsMake] tasks of the project share. */
internal fun configureModuleMakeDefaults(project: Project, settings: ModuleMakeTaskSettings) {
    val libraryRoots = libraryRoots(project, settings)
    val workerClasspath = project.files(workerCodeLocation(), settings.workerConfiguration)
    val workerTemporaryDirectory = project.layout.buildDirectory.dir("tmp/mpsModuleMake")
    val workerSlot = registerWorkerSlot(project)

    project.tasks.withType(MpsMake::class.java).configureEach {
        generatorOptions.convention(GeneratorOptions.DEFAULTS)
        mpsHome.set(settings.mpsDefaults.mpsHome)
        javaLauncher.set(settings.mpsDefaults.javaLauncher)
        pathVariables.set(settings.mpsDefaults.pathVariables)
        this.libraryRoots.from(libraryRoots)
        this.workerClasspath.from(workerClasspath)
        this.workerTemporaryDirectory.set(workerTemporaryDirectory)
        maxHeapSize.convention(DEFAULT_WORKER_MAX_HEAP)
        usesService(workerSlot)

        dependsOn(settings.resolveMpsLibraries)
        mustRunAfter(BasePlugin.CLEAN_TASK_NAME, CLEAN_MPS_GENERATED_TASK_NAME)
    }
}

/**
 * Configures [task] to make the build solutions of [builds]. Modules that [moduleMakes] make are only loaded, after
 * their makes.
 */
internal fun configureBuildScriptMake(
    task: MakeBuildSolutions,
    builds: () -> List<PlannedBuild>,
    moduleMakes: () -> ModuleMakeTasks?,
    files: MpsFiles,
) {
    val project = task.project
    task.builds.set(project.provider(builds))
    task.madeSeparately.set(project.provider { moduleMakes()?.byModule?.keys.orEmpty() })
    task.buildFiles.from(project.provider { builds().mapNotNull { it.buildFile } })
    task.dependsOn(Callable {
        val byModule = moduleMakes()?.byModule ?: return@Callable emptyList<Any>()
        planBuildScriptMake(builds(), byModule.keys, files).madeSeparately.map(byModule::getValue)
    })
}

/** Registers one [MpsModuleMake] task per make of [makes]. */
internal fun registerModuleMakes(
    project: Project,
    makes: List<PlannedMake>,
    settings: ModuleMakeTaskSettings,
): ModuleMakeTasks {
    val tasks = makes.associateWith { make ->
        val cycle = make.cycle
        project.tasks.register(cycle.taskName, MpsModuleMake::class.java) {
            group = MODULE_MAKE_GROUP
            description = "Generates and compiles ${cycle.targets.joinToString { it.name }}."

            targetDescriptors.from(cycle.targets.map { it.file })
            targetModels.from(cycle.targets.flatMap { target -> target.allModules.flatMap { it.modelRootDirectories } }.distinct())
            closureDescriptors.from(cycle.closure.map { it.file }.distinct())
            outputDirectories.from(cycle.targets.flatMap { target -> target.allModules.flatMap { moduleMakeOutputs(it).directories } })

            generatorOptions.set(make.generatorOptions)
            javaLevel.set(make.javaLevel)

            val moduleDirectories = (cycle.targets + cycle.closure).map { it.moduleDirectory }
            dependsOn(Callable {
                settings.bundledDependencies.filter { dependency ->
                    val destination = dependency.destinationDir.orNull?.asFile ?: return@filter false
                    moduleDirectories.any { destination.startsWith(it) }
                }.map { it.resolveTask }
            })
        }
    }
    val taskByCycle = tasks.mapKeys { it.key.cycle }
    for ((make, task) in tasks) {
        task.configure { dependsOn(make.cycle.dependencies.map(taskByCycle::getValue)) }
    }

    return ModuleMakeTasks(
        byBuild = tasks.entries.groupBy({ it.key.cycle.buildName }, { it.value }),
        byModule = tasks.entries.flatMap { (make, task) -> make.cycle.targets.map { it.uuid to task } }.toMap(),
    )
}

/**
 * Packaged artifacts: the external libraries extracted by `resolveMpsLibraries` and the artifacts folders of builds of
 * other projects.
 */
private fun libraryRoots(project: Project, settings: ModuleMakeTaskSettings): FileCollection {
    val extracted = settings.resolveMpsLibraries.flatMap { it.destinationDirectory }.map { directory ->
        directory.asFile.listFiles()?.filter { it.isDirectory }.orEmpty()
    }
    val otherProjectsArtifacts = settings.mpsLibraries.map { cfg ->
        cfg.incoming.artifactView {
            componentFilter { it is ProjectComponentIdentifier }
            attributes.attribute(ArtifactTypeDefinition.ARTIFACT_TYPE_ATTRIBUTE, ArtifactTypeDefinition.DIRECTORY_TYPE)
        }.files
    }
    return project.files(extracted, otherProjectsArtifacts)
}
