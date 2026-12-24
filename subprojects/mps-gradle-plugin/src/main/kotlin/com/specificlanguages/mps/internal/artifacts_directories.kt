package com.specificlanguages.mps.internal

import com.specificlanguages.mps.MainBuild
import com.specificlanguages.mps.MpsAttributes
import com.specificlanguages.mps.MpsBuild
import java.io.File
import java.util.Date
import org.gradle.api.DomainObjectCollection
import org.gradle.api.NamedDomainObjectProvider
import org.gradle.api.artifacts.ConsumableConfiguration
import org.gradle.api.artifacts.PublishArtifact
import org.gradle.api.artifacts.type.ArtifactTypeDefinition
import org.gradle.api.provider.ProviderFactory
import org.gradle.api.tasks.TaskDependency

internal const val ARTIFACT_DIRECTORIES_VARIANT = "artifactDirectories"

/**
 * Adds a secondary variant to [apiElements] that exposes the artifacts directories of published main MPS builds instead
 * of the zip, for other Gradle projects that depend on this one. The variant must not be published because its
 * artifacts are directories.
 */
@Suppress("UnstableApiUsage")
internal fun registerArtifactDirectoriesVariant(
    apiElements: NamedDomainObjectProvider<ConsumableConfiguration>,
    mpsBuilds: DomainObjectCollection<MpsBuild>,
    providers: ProviderFactory,
) {
    apiElements.configure {
        outgoing.variants.create(ARTIFACT_DIRECTORIES_VARIANT) {
            attributes.attribute(MpsAttributes.CONTENTS, MpsAttributes.CONTENTS_ARTIFACTS)
            attributes.attribute(ArtifactTypeDefinition.ARTIFACT_TYPE_ATTRIBUTE, ArtifactTypeDefinition.DIRECTORY_TYPE)
            artifacts.addAllLater(
                providers.provider {
                    mpsBuilds
                        .withType(MainBuild::class.java)
                        .filter { it.published.get() }
                        .map(::MainBuildArtifactsDirectory)
                }
            )
        }
    }
    markVariantMakesModulesSeparately(apiElements, ARTIFACT_DIRECTORIES_VARIANT, false)
}

/**
 * Passes the artifacts directories that the Ant build scripts of each MPS build may depend on to its Ant tasks:
 * - the published main MPS builds of the Gradle project dependencies among [libraries]. The Ant tasks also depend on
 *   assembling these MPS builds.
 * - the MPS builds of this Gradle project that the MPS build depends on, directly or indirectly.
 * - the top-level directories of the extracted external [libraries]. Zips produced by this plugin contain the artifacts
 *   directory of each published main MPS build as a top-level directory. The directories are listed when the Ant tasks
 *   run, after the external libraries have been extracted.
 */
internal fun configureArtifactsDirectories(
    mpsBuilds: DomainObjectCollection<MpsBuild>,
    libraries: MpsLibraries,
    providers: ProviderFactory,
) {
    val otherProjectsArtifacts = libraries.gradleProjectDependencyArtifactsDirectories

    val librariesArtifacts =
        libraries.externalLibraryDirectories.elements.map { directories ->
            directories.flatMap { directory ->
                directory.asFile.listFiles()?.filter { it.isDirectory }.orEmpty()
            }
        }

    mpsBuilds.configureEach {
        val build = this
        val buildDependenciesArtifacts = providers.provider {
            transitiveDependencies(build).mapNotNull { it.artifactsDirectory.locationOnly.orNull?.asFile }
        }

        antTasks().forEach { task ->
            task.configure {
                artifactsDirectories.from(otherProjectsArtifacts)
                artifactsDirectories.from(buildDependenciesArtifacts)
                artifactsDirectories.from(librariesArtifacts)
            }
        }
    }
}

private fun transitiveDependencies(build: MpsBuild): Set<MainBuild> {
    val result = linkedSetOf<MainBuild>()
    val pending = ArrayDeque(build.dependencies.get())
    while (pending.isNotEmpty()) {
        val dependency = pending.removeFirst()
        if (result.add(dependency)) {
            pending.addAll(dependency.dependencies.get())
        }
    }
    return result
}

/**
 * The artifacts directory of a main MPS build, built by its `assemble` task.
 *
 * `ConfigurationVariant.artifact(...)` would create and configure the artifact for us, but it adds the artifact
 * immediately, so it would have to be called once [MainBuild.published] is known. That is not the case in
 * `mps.builds.all { ... }`: `create(name) { ... }` adds an MPS build to the container before running its configuration
 * block. Implementing [PublishArtifact] lets [registerArtifactDirectoriesVariant] add the artifacts lazily through
 * `addAllLater`. Gradle's own plugins use the internal `LazyPublishArtifact` class for the same purpose.
 */
private class MainBuildArtifactsDirectory(private val build: MainBuild) : PublishArtifact {
    override fun getName(): String = file.name

    override fun getExtension(): String = ""

    override fun getType(): String = ArtifactTypeDefinition.DIRECTORY_TYPE

    override fun getClassifier(): String? = null

    override fun getFile(): File = build.artifactsDirectory.locationOnly.get().asFile

    override fun getDate(): Date? = null

    override fun getBuildDependencies(): TaskDependency = TaskDependency { setOf(build.assembleTask.get()) }
}
