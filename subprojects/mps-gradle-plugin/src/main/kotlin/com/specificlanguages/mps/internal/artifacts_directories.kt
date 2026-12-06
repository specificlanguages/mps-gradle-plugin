package com.specificlanguages.mps.internal

import com.specificlanguages.mps.MainBuild
import com.specificlanguages.mps.MpsBuild
import org.gradle.api.DomainObjectCollection
import org.gradle.api.NamedDomainObjectProvider
import org.gradle.api.artifacts.ConsumableConfiguration
import org.gradle.api.artifacts.PublishArtifact
import org.gradle.api.artifacts.ResolvableConfiguration
import org.gradle.api.artifacts.component.ProjectComponentIdentifier
import org.gradle.api.artifacts.type.ArtifactTypeDefinition
import org.gradle.api.attributes.AttributeDisambiguationRule
import org.gradle.api.attributes.AttributesSchema
import org.gradle.api.attributes.MultipleCandidatesDetails
import org.gradle.api.provider.ProviderFactory
import org.gradle.api.tasks.Sync
import org.gradle.api.tasks.TaskDependency
import org.gradle.api.tasks.TaskProvider
import java.io.File
import java.util.Date

internal const val ARTIFACT_DIRECTORIES_VARIANT = "artifactDirectories"

/**
 * Adds a secondary variant to [apiElements] that exposes the artifacts directories of published main builds instead of
 * the zip, for other projects that depend on this one. The variant must not be published because its artifacts are
 * directories.
 */
internal fun registerArtifactDirectoriesVariant(
    apiElements: NamedDomainObjectProvider<ConsumableConfiguration>,
    mpsBuilds: DomainObjectCollection<MpsBuild>,
    providers: ProviderFactory,
    attributesSchema: AttributesSchema
) {
    attributesSchema.attribute(ArtifactTypeDefinition.ARTIFACT_TYPE_ATTRIBUTE) {
        disambiguationRules.add(PreferZipArtifactType::class.java)
    }

    apiElements.configure {
        outgoing.variants.create(ARTIFACT_DIRECTORIES_VARIANT) {
            attributes.attribute(ArtifactTypeDefinition.ARTIFACT_TYPE_ATTRIBUTE, ArtifactTypeDefinition.DIRECTORY_TYPE)
            artifacts.addAllLater(providers.provider {
                mpsBuilds.withType(MainBuild::class.java)
                    .filter { it.published.get() }
                    .map(::BuildArtifactsDirectory)
            })
        }
    }
}

/**
 * Selects the zip over the artifacts directories and the build solution descriptors when the consumer does not ask for
 * an artifact type.
 */
internal abstract class PreferZipArtifactType : AttributeDisambiguationRule<String> {
    override fun execute(details: MultipleCandidatesDetails<String>) {
        if (details.consumerValue == null) {
            details.candidateValues
                .singleOrNull { it != ArtifactTypeDefinition.DIRECTORY_TYPE && it != BUILD_SOLUTION_ARTIFACT_TYPE }
                ?.let(details::closestMatch)
        }
    }
}

/**
 * Passes the artifacts directories that the Ant scripts of each build may depend on to its Ant tasks:
 * - the published main builds of other projects in [mpsLibraries]. The Ant tasks also depend on assembling these
 *   builds.
 * - the builds of this project that the build depends on, directly or indirectly.
 * - the top-level directories of the libraries extracted by [resolveMpsLibraries]. Zips produced by this plugin contain
 *   the artifacts directory of each published main build as a top-level directory. The directories are listed when the
 *   Ant tasks run, after [resolveMpsLibraries] has extracted the libraries.
 */
internal fun configureArtifactsDirectories(
    mpsBuilds: DomainObjectCollection<MpsBuild>,
    mpsLibraries: NamedDomainObjectProvider<ResolvableConfiguration>,
    resolveMpsLibraries: TaskProvider<Sync>,
    providers: ProviderFactory
) {
    val otherProjectsArtifacts = mpsLibraries.map { cfg ->
        cfg.incoming.artifactView {
            componentFilter { it is ProjectComponentIdentifier }
            attributes.attribute(
                ArtifactTypeDefinition.ARTIFACT_TYPE_ATTRIBUTE,
                ArtifactTypeDefinition.DIRECTORY_TYPE
            )
        }.files
    }

    val librariesArtifacts = resolveMpsLibraries.flatMap { it.destinationDirectory }.map { directory ->
        directory.asFile.listFiles()?.filter { it.isDirectory }.orEmpty()
    }

    mpsBuilds.configureEach {
        val build = this
        val buildDependenciesArtifacts = providers.provider {
            transitiveDependencies(build).mapNotNull { it.buildArtifactsDirectory.orNull?.asFile }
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
 * The artifacts directory of a main build, built by its `assemble` task.
 *
 * `ConfigurationVariant.artifact(...)` would create and configure the artifact for us, but it adds the artifact
 * immediately, so it would have to be called once [MainBuild.published] is known. That is not the case in
 * `mpsBuilds.all { ... }`: `create(name) { ... }` adds a build to the container before running its configuration
 * block. Implementing [PublishArtifact] lets [registerArtifactDirectoriesVariant] add the artifacts lazily through
 * `addAllLater`. Gradle's own plugins use the internal `LazyPublishArtifact` class for the same purpose.
 */
private class BuildArtifactsDirectory(private val build: MainBuild) : PublishArtifact {
    override fun getName(): String = file.name
    override fun getExtension(): String = ""
    override fun getType(): String = ArtifactTypeDefinition.DIRECTORY_TYPE
    override fun getClassifier(): String? = null
    override fun getFile(): File = build.buildArtifactsDirectory.get().asFile
    override fun getDate(): Date? = null
    override fun getBuildDependencies(): TaskDependency = TaskDependency { setOf(build.assembleTask.get()) }
}
