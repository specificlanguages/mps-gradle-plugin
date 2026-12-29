package com.specificlanguages.mps.internal

import com.specificlanguages.mps.MainBuild
import com.specificlanguages.mps.MpsBuild
import org.gradle.api.DomainObjectCollection
import org.gradle.api.provider.ProviderFactory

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
