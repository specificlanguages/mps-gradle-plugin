package com.specificlanguages.mps.internal.modulemake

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

private const val CLEAN_MPS_GENERATED_TASK_NAME = "cleanMpsGenerated"

/**
 * Default worker heap. MPS-generated Ant scripts give their `generate` task 512 MB unless the build project sets
 * `generationMaxHeapSizeInMb`; MPS-extensions sets 2024.
 */
private const val DEFAULT_WORKER_MAX_HEAP = "2g"

/** What the make tasks of a project are configured with. */
internal class ModuleMakeTaskSettings(
    val mpsDefaults: MpsDefaultsExtension,
    val resolveMpsLibraries: TaskProvider<Sync>,
    val mpsLibraries: NamedDomainObjectProvider<ResolvableConfiguration>,
    val workerConfiguration: NamedDomainObjectProvider<Configuration>,
)

/** Configures what all [MpsMake] tasks of the project share. */
internal fun configureModuleMakeDefaults(project: Project, settings: ModuleMakeTaskSettings) {
    val pluginRoots = pluginRoots(project, settings)
    val workerClasspath = project.files(workerCodeLocation(), settings.workerConfiguration)
    val workerTemporaryDirectory = project.layout.buildDirectory.dir("tmp/mpsModuleMake")
    val workerSlot = registerWorkerSlot(project)

    project.tasks.withType(MpsMake::class.java).configureEach {
        generatorOptions.convention(GeneratorOptions.DEFAULTS)
        mpsHome.set(settings.mpsDefaults.mpsHome)
        javaLauncher.set(settings.mpsDefaults.javaLauncher)
        pathVariables.set(settings.mpsDefaults.pathVariables)
        this.pluginRoots.from(pluginRoots)
        this.workerClasspath.from(workerClasspath)
        this.workerTemporaryDirectory.set(workerTemporaryDirectory)
        maxHeapSize.convention(DEFAULT_WORKER_MAX_HEAP)
        usesService(workerSlot)

        dependsOn(pluginRoots)
        dependsOn(settings.resolveMpsLibraries)
        mustRunAfter(BasePlugin.CLEAN_TASK_NAME, CLEAN_MPS_GENERATED_TASK_NAME)
    }
}

/** Configures [task] to make the build solutions of [builds]. */
internal fun configureBuildScriptMake(task: MakeBuildSolutions, builds: () -> List<PlannedBuild>) {
    val project = task.project
    task.builds.set(project.provider(builds))
}

/**
 * Artifacts roots: the external libraries extracted by `resolveMpsLibraries` and the artifacts directories of MPS
 * builds of other Gradle projects.
 */
private fun pluginRoots(project: Project, settings: ModuleMakeTaskSettings): FileCollection {
    val extracted = settings.resolveMpsLibraries.flatMap { it.destinationDirectory }.map { directory ->
        directory.asFile.listFiles()?.filter { it.isDirectory }.orEmpty()
    }
    val otherProjectsArtifacts = settings.mpsLibraries.map { configuration ->
        configuration.incoming.artifactView {
            componentFilter { it is ProjectComponentIdentifier }
            attributes.attribute(ArtifactTypeDefinition.ARTIFACT_TYPE_ATTRIBUTE, ArtifactTypeDefinition.DIRECTORY_TYPE)
        }.files
    }
    return project.files(extracted, otherProjectsArtifacts)
}
