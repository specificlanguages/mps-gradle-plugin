package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.BundledDependency
import com.specificlanguages.mps.DefaultMpsExtension
import com.specificlanguages.mps.MakeBuildSolutions
import com.specificlanguages.mps.MakeModuleCycle
import com.specificlanguages.mps.MakeTask
import com.specificlanguages.mps.MpsExtension
import com.specificlanguages.mps.deps.ModuleId
import com.specificlanguages.mps.internal.ConfigurationNames
import com.specificlanguages.mps.internal.MpsLibraries
import com.specificlanguages.mps.internal.isModuleDescriptor
import com.specificlanguages.mps.internal.mustRunAfterCleanTasks
import com.specificlanguages.mpsplatformcache.MpsPlatformCachePlugin
import java.util.concurrent.Callable
import org.gradle.api.GradleException
import org.gradle.api.NamedDomainObjectProvider
import org.gradle.api.Project
import org.gradle.api.artifacts.Configuration
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.FileCollection
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.TaskProvider
import org.gradle.language.base.plugins.LifecycleBasePlugin

internal const val GENERATE_BUILD_SCRIPTS_TASK_NAME = "generateBuildScripts"
internal const val MODULE_CYCLE_MAKE_TASK_GROUP = "mps make"

internal fun Project.registerWorkerConfiguration(): NamedDomainObjectProvider<Configuration> =
    configurations.register(ConfigurationNames.MPS_MAKE_WORKER) {
        isCanBeConsumed = false
        isTransitive = false

        defaultDependencies { add(project.dependencies.create(DEFAULT_PROJECT_LOADER_DEPENDENCY)) }
    }

internal fun Project.registerExecuteGeneratorsConfiguration(): NamedDomainObjectProvider<Configuration> =
    configurations.register(ConfigurationNames.EXECUTE_GENERATORS) {
        isCanBeConsumed = false

        defaultDependencies { add(project.dependencies.create(DEFAULT_EXECUTE_GENERATORS_DEPENDENCY)) }
    }

internal fun Project.configureMakeTaskDefaults(mps: MpsExtension, libraries: MpsLibraries) {
    tasks.withType(MakeTask::class.java).configureEach {
        mustRunAfterCleanTasks()
        usesService(mps.parallelismService)
        mpsHome.set(mps.mpsHome)
        // Each external library directory is an artifact root, which the make worker searches recursively for modules.
        artifactRoots.from(libraries.externalLibraryDirectories)
        pathVariables.set(mps.pathVariables)
        javaLauncher.convention(mps.javaLauncher)
        maxHeapSize.convention("2g")
        workerDirectory.convention(layout.buildDirectory.dir("tmp/mpsMakeWorker"))
        extraOutputPathsByModule.convention(emptyMap())
    }
}

/**
 * Registers `generateBuildScripts` in its default `execute-generators` mode and wires every MPS build's Ant tasks to
 * depend on it. If the Gradle project opts into `makeModulesSeparately()`, [enableMakingModulesSeparatelyInMakeTasks]
 * reconfigures it to run in the cacheable make worker.
 */
internal fun Project.registerGenerateBuildScriptsTask(
    mps: DefaultMpsExtension,
    libraries: MpsLibraries,
    executeGeneratorsConfiguration: NamedDomainObjectProvider<Configuration>,
    moduleDepsReader: ModuleDepsReader,
): TaskProvider<MakeBuildSolutions> {
    val generateBuildScriptsTask =
        tasks.register(GENERATE_BUILD_SCRIPTS_TASK_NAME, MakeBuildSolutions::class.java) {
            group = LifecycleBasePlugin.BUILD_GROUP
            description = "Generates the Ant build scripts of all MPS builds by making their build solutions."

            dependsOn(libraries.setupTask)
            useExecuteGenerators.convention(true)
            generateBackendClasspath.from(executeGeneratorsConfiguration)
            environment.putAll(providers.environmentVariablesPrefixedBy(""))
            buildSolutionDescriptorsByProject.putAll(
                providers.provider {
                    mps.builds.groupBy({ it.mpsProjectDirectory.get() }, { it.buildSolutionDescriptor.get() })
                }
            )
            missingDepsFiles.convention(providers.provider { moduleDepsReader.missingDepsFiles })
            outputs.upToDateWhen { missingDepsFiles.get().isEmpty() }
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

/**
 * Switches `generateBuildScripts` to the make worker, wires `mpsDistribution` onto make tasks, registers the per-module
 * `make_<module>` tasks for [plan], and points each MPS build's `generate<Name>` task at them instead of Ant.
 */
internal fun Project.enableMakingModulesSeparatelyInMakeTasks(
    plan: MakeTaskPlan,
    mps: MpsExtension,
    libraries: MpsLibraries,
) {
    val generateBuildScriptsTask = tasks.named(GENERATE_BUILD_SCRIPTS_TASK_NAME, MakeBuildSolutions::class.java)
    val workerConfiguration = configurations.named(ConfigurationNames.MPS_MAKE_WORKER)
    val mpsDistributionFiles = mpsDistribution(mps.mpsHome)
    tasks.withType(MakeTask::class.java).configureEach { mpsDistribution.from(mpsDistributionFiles) }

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
        dependencySources.from(libraries.optedInGradleProjectDependencyBuildSolutions)
    }

    val makeTasksByBuild =
        if (plan.missingDepsFiles.isNotEmpty()) {
            generateBuildScriptsTask.configure { missingDepsFiles.set(plan.missingDepsFiles) }
            emptyMap()
        } else {
            val sources = SourceFileCollections(objects)
            val externalViews = ExternalModuleViews(libraries)
            val nonOptedInArtifacts = libraries.nonOptedInGradleProjectDependencyArtifactsDirectories
            generateBuildScriptsTask.configure {
                configureBuildSolutionPlan(
                    plan.buildSolutionPlan,
                    libraries,
                    sources,
                    externalViews,
                    nonOptedInArtifacts,
                )
            }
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

private fun MakeBuildSolutions.configureBuildSolutionPlan(
    buildSolutionPlan: BuildSolutionMakeTaskPlan,
    libraries: MpsLibraries,
    sources: SourceFileCollections,
    externalViews: ExternalModuleViews,
    nonOptedInArtifacts: Provider<FileCollection>,
) {
    val buildSolutionFiles = buildSolutionPlan.files
    dependsOn(libraries.optedInGradleProjectDependencyBuildSolutions)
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
    generateBuildScriptsTask: TaskProvider<MakeBuildSolutions>,
    workerConfiguration: NamedDomainObjectProvider<Configuration>,
    bundledDependencies: Collection<BundledDependency>,
    sources: SourceFileCollections,
    externalViews: ExternalModuleViews,
    nonOptedInArtifacts: Provider<FileCollection>,
): Map<String, List<TaskProvider<MakeModuleCycle>>> {
    val registered = cyclePlans.map { cyclePlan ->
        cyclePlan to
            tasks.register(cyclePlan.gradleTaskName, MakeModuleCycle::class.java) {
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
