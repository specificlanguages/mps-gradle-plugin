package com.specificlanguages.mps.internal

import com.specificlanguages.mps.MpsBuild
import org.gradle.api.DomainObjectCollection
import org.gradle.api.tasks.Sync
import org.gradle.api.tasks.TaskProvider

/**
 * Passes the top-level directories of the MPS libraries extracted by [resolveMpsLibraries] to the Ant tasks of all
 * [mpsBuilds] as artifacts directories.
 *
 * Zips produced by this plugin contain the artifacts directory of each published main build as a top-level directory.
 * The directories are listed when the Ant tasks run, after [resolveMpsLibraries] has extracted the libraries.
 */
internal fun configureLibrariesArtifactsDirectories(
    mpsBuilds: DomainObjectCollection<MpsBuild>,
    resolveMpsLibraries: TaskProvider<Sync>
) {
    val librariesArtifactsDirectories = resolveMpsLibraries.flatMap { it.destinationDirectory }.map { directory ->
        directory.asFile.listFiles()?.filter { it.isDirectory }.orEmpty()
    }

    mpsBuilds.configureEach {
        antTasks().forEach { task ->
            task.configure {
                artifactsDirectories.from(librariesArtifactsDirectories)
            }
        }
    }
}
