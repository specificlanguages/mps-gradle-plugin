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
import org.gradle.api.tasks.TaskDependency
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
        disambiguationRules.add(PreferNonDirectoryArtifactType::class.java)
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
 * Selects the zip over the artifacts directories when the consumer does not ask for an artifact type.
 */
internal abstract class PreferNonDirectoryArtifactType : AttributeDisambiguationRule<String> {
    override fun execute(details: MultipleCandidatesDetails<String>) {
        if (details.consumerValue == null) {
            details.candidateValues.singleOrNull { it != ArtifactTypeDefinition.DIRECTORY_TYPE }?.let(details::closestMatch)
        }
    }
}

/**
 * Passes the artifacts directories of the main builds that the Ant scripts of each build may depend on to its Ant
 * tasks: the builds of this project that the build depends on, directly or indirectly, and the published main builds
 * of other projects in [mpsLibraries]. The Ant tasks also depend on assembling the builds of the other projects.
 */
internal fun configureProjectDependencies(
    mpsBuilds: DomainObjectCollection<MpsBuild>,
    mpsLibraries: NamedDomainObjectProvider<ResolvableConfiguration>,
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

    mpsBuilds.configureEach {
        val build = this
        val buildDependenciesArtifacts = providers.provider {
            transitiveDependencies(build).mapNotNull { it.buildArtifactsDirectory.orNull?.asFile }
        }

        antTasks().forEach { task ->
            task.configure {
                artifactsDirectories.from(otherProjectsArtifacts)
                artifactsDirectories.from(buildDependenciesArtifacts)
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
 * The artifacts directory of a main build, built by its assemble task.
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
