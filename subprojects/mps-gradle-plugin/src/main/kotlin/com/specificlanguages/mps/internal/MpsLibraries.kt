package com.specificlanguages.mps.internal

import com.specificlanguages.mps.BundledDependency
import com.specificlanguages.mps.MpsAttributes
import com.specificlanguages.mps.deps.ModuleId
import java.util.concurrent.Callable
import java.util.concurrent.ConcurrentHashMap
import org.gradle.api.DomainObjectCollection
import org.gradle.api.NamedDomainObjectProvider
import org.gradle.api.Project
import org.gradle.api.Task
import org.gradle.api.artifacts.DependencyScopeConfiguration
import org.gradle.api.artifacts.ProjectDependency
import org.gradle.api.artifacts.ResolvableConfiguration
import org.gradle.api.artifacts.component.ProjectComponentIdentifier
import org.gradle.api.artifacts.type.ArtifactTypeDefinition
import org.gradle.api.attributes.AttributeContainer
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.FileCollection
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.Sync
import org.gradle.api.tasks.TaskProvider
import org.gradle.kotlin.dsl.assign

/**
 * The dependencies that the `api`, `testImplementation` and `embedded` dependency scopes of a Gradle project declare,
 * resolved together through the `mpsLibraries` configuration: external libraries, which the `resolveMpsLibraries` task
 * extracts by default, and Gradle project dependencies. Also the `setup` task, which prepares them and the bundled
 * dependencies so that the Gradle project can be opened in MPS.
 */
internal class MpsLibraries
@Suppress("UnstableApiUsage")
constructor(
    /** The `api` dependency scope, whose dependencies are visible to the consumers of the Gradle project. */
    val api: NamedDomainObjectProvider<DependencyScopeConfiguration>,
    private val exportedScopes: List<NamedDomainObjectProvider<DependencyScopeConfiguration>>,
    private val mpsLibrariesConfiguration: NamedDomainObjectProvider<ResolvableConfiguration>,
    private val exportedMpsLibrariesConfiguration: NamedDomainObjectProvider<ResolvableConfiguration>,
    /** The `setup` task, which sets up the Gradle project and those it depends on to be opened in MPS. */
    val setupTask: TaskProvider<Task>,
    /** The external library directories configured on `mps.externalLibraryDirectories`. */
    val externalLibraryDirectories: FileCollection,
) {
    private val moduleOutputViews = ConcurrentHashMap<ModuleId, Provider<FileCollection>>()
    private val exportedModuleOutputViews = ConcurrentHashMap<ModuleId, Provider<FileCollection>>()

    /** The artifacts directories of the published main builds of the Gradle project dependencies. */
    val gradleProjectDependencyArtifactsDirectories: Provider<FileCollection>
        get() =
            gradleProjectDependencyArtifacts(
                MpsAttributes.CONTENTS_ARTIFACTS,
                ArtifactTypeDefinition.DIRECTORY_TYPE,
            )

    /**
     * The artifacts directories of the published main builds of the Gradle project dependencies that don't opt in to
     * `makeModulesSeparately()`.
     */
    val nonOptedInGradleProjectDependencyArtifactsDirectories: Provider<FileCollection>
        get() =
            gradleProjectDependencyArtifacts(
                MpsAttributes.CONTENTS_ARTIFACTS,
                ArtifactTypeDefinition.DIRECTORY_TYPE,
                makesModulesSeparately = false,
            )

    /** The build solution sources published by Gradle project dependencies that opt in to `makeModulesSeparately()`. */
    val optedInGradleProjectDependencyBuildSolutions: Provider<FileCollection>
        get() =
            gradleProjectDependencyArtifacts(
                MpsAttributes.CONTENTS_BUILD_SOLUTIONS,
                makesModulesSeparately = true,
            )

    /** Whether any exported (`api` or `embedded`) scope of this Gradle project declares a Gradle project dependency. */
    fun hasExportedGradleProjectDependencies(): Boolean = exportedScopes.any {
        it.get().allDependencies.withType(ProjectDependency::class.java).isNotEmpty()
    }

    /**
     * The descriptors, sources and outputs of the external module [moduleId] and its export closure from opted-in
     * Gradle project dependencies across all dependency scopes, cached per [moduleId].
     */
    fun gradleProjectDependencyModuleOutputs(moduleId: ModuleId): Provider<FileCollection> =
        moduleOutputViews.computeIfAbsent(moduleId) { moduleOutputsView(mpsLibrariesConfiguration, moduleId) }

    /**
     * The descriptors, sources and outputs of the external module [moduleId] and its export closure from opted-in `api`
     * or `embedded` Gradle project dependencies, cached per [moduleId], excluding `testImplementation`.
     */
    fun exportedGradleProjectDependencyModuleOutputs(moduleId: ModuleId): Provider<FileCollection> =
        exportedModuleOutputViews.computeIfAbsent(moduleId) {
            moduleOutputsView(exportedMpsLibrariesConfiguration, moduleId)
        }

    @Suppress("UnstableApiUsage")
    private fun moduleOutputsView(
        configuration: NamedDomainObjectProvider<ResolvableConfiguration>,
        moduleId: ModuleId,
    ): Provider<FileCollection> =
        projectArtifactView(configuration) {
            attribute(MpsAttributes.CONTENTS, MPS_CONTENTS_MODULE_OUTPUTS)
            attribute(MPS_MODULE_ATTRIBUTE, moduleId.value())
        }

    /**
     * The artifacts with [contents], in the form of [artifactType] if given, filtered by [makesModulesSeparately] if
     * given, that the Gradle project dependencies offer through their `apiElements`.
     */
    private fun gradleProjectDependencyArtifacts(
        contents: String,
        artifactType: String? = null,
        makesModulesSeparately: Boolean? = null,
    ): Provider<FileCollection> = projectArtifactView {
        attribute(MpsAttributes.CONTENTS, contents)
        artifactType?.let { attribute(ArtifactTypeDefinition.ARTIFACT_TYPE_ATTRIBUTE, it) }
        makesModulesSeparately?.let {
            attribute(
                MPS_MAKES_MODULES_SEPARATELY_ATTRIBUTE,
                if (it) MPS_MAKES_MODULES_SEPARATELY_TRUE else MPS_MAKES_MODULES_SEPARATELY_FALSE,
            )
        }
    }

    @Suppress("UnstableApiUsage")
    private fun projectArtifactView(
        configuration: NamedDomainObjectProvider<ResolvableConfiguration> = mpsLibrariesConfiguration,
        configure: AttributeContainer.() -> Unit,
    ): Provider<FileCollection> = configuration.map { resolved ->
        resolved.incoming
            .artifactView {
                componentFilter { it is ProjectComponentIdentifier }
                attributes(configure)
            }
            .files
    }
}

/**
 * Registers the dependency scopes, the `mpsLibraries` configuration and the `resolveMpsLibraries` and `setup` tasks of
 * the Gradle project. The `setup` task also runs `setup` of the Gradle project dependencies and resolves
 * [bundledDependencies].
 */
@Suppress("UnstableApiUsage")
internal fun Project.registerMpsLibraries(
    externalLibraryDirectories: ConfigurableFileCollection,
    bundledDependencies: DomainObjectCollection<BundledDependency>,
): MpsLibraries {
    val api = configurations.dependencyScope(ConfigurationNames.API)
    val testImplementation =
        configurations.dependencyScope(ConfigurationNames.TEST_IMPLEMENTATION) {
            extendsFrom(api.get())
        }
    val embedded = configurations.dependencyScope(ConfigurationNames.EMBEDDED)
    val exportedScopes = listOf(api, embedded)
    val dependencyScopes = listOf(api, testImplementation, embedded)

    val mpsLibraries =
        configurations.resolvable(ConfigurationNames.MPS_LIBRARIES) {
            extendsFrom(*dependencyScopes.map { it.get() }.toTypedArray())
            // Packaged modules. Artifact views ask for other contents, or pick the form by artifact type.
            attributes.attribute(MpsAttributes.CONTENTS, MpsAttributes.CONTENTS_ARTIFACTS)
        }
    val exportedMpsLibraries =
        configurations.resolvable(ConfigurationNames.EXPORTED_MPS_LIBRARIES) {
            extendsFrom(*exportedScopes.map { it.get() }.toTypedArray())
            attributes.attribute(MpsAttributes.CONTENTS, MpsAttributes.CONTENTS_ARTIFACTS)
        }

    val resolveTask = registerResolveMpsLibrariesTask(mpsLibraries)
    externalLibraryDirectories.convention(resolveTask.flatMap { it.destinationDirectory })
    val setupTask = registerSetupTask(externalLibraryDirectories, bundledDependencies, dependencyScopes)

    return MpsLibraries(
        api,
        exportedScopes,
        mpsLibraries,
        exportedMpsLibraries,
        setupTask,
        externalLibraryDirectories,
    )
}

@Suppress("UnstableApiUsage")
private fun Project.registerResolveMpsLibrariesTask(
    mpsLibraries: NamedDomainObjectProvider<ResolvableConfiguration>
): TaskProvider<Sync> =
    tasks.register("resolveMpsLibraries", Sync::class.java) {
        // Gradle project dependencies are skipped: setup expects their sources to be found through project library
        // entries, and the Ant tasks use their artifacts directories directly (see configureArtifactsDirectories),
        // so they don't need to be zipped and unzipped.
        val externalLibraries = mpsLibraries.map { cfg ->
            cfg.incoming.artifactView { componentFilter { it !is ProjectComponentIdentifier } }.files
        }
        dependsOn(externalLibraries)
        from(externalLibraries.map { files -> files.map(project::zipTree) })

        into(layout.buildDirectory.dir("dependencies"))
        // Without external libraries, the external libraries directory is still created, empty: make tasks pass it
        // to the make worker as an artifact root, and MPS fails to start if an artifact root does not exist.
        skipWhenSourceIsEmpty = false
        group = "build setup"
        description = "Downloads and extracts all external MPS libraries."
    }

@Suppress("UnstableApiUsage")
private fun Project.registerSetupTask(
    externalLibraryDirectories: ConfigurableFileCollection,
    bundledDependencies: DomainObjectCollection<BundledDependency>,
    dependencyScopes: List<NamedDomainObjectProvider<DependencyScopeConfiguration>>,
): TaskProvider<Task> =
    tasks.register("setup") {
        dependsOn(externalLibraryDirectories)
        dependsOn(Callable { bundledDependencies.map(BundledDependency::resolveTask) })
        dependsOn(
            Callable {
                dependencyScopes
                    .map { it.get() }
                    .flatMap { it.dependencies.withType(ProjectDependency::class.java) }
                    .map { dependency -> if (dependency.path == ":") ":setup" else "${dependency.path}:setup" }
                    .distinct()
            }
        )

        group = "build setup"
        description =
            "Sets up the Gradle project and the Gradle projects it depends on so that it can be opened in MPS."
    }
