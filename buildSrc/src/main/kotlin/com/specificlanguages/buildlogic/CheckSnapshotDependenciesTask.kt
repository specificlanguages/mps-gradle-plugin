package com.specificlanguages.buildlogic

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.provider.ListProperty
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault

/** Parsed `group:name:version` coordinates of a project dependency, shared across release and publication checks. */
internal data class DependencyCoordinate(val group: String, val name: String, val version: String) {
    companion object {
        fun parse(coordinates: String): DependencyCoordinate {
            val (group, name, version) = coordinates.split(":", limit = 3)
            return DependencyCoordinate(group, name, version)
        }
    }
}

/**
 * Describes each project dependency in [dependencyCoordinates] whose version cannot be depended on by [targetVersion]:
 * snapshots are never allowed, and stable releases cannot depend on prereleases. Returns a map from raw coordinate
 * string to a human-readable problem message.
 */
internal fun incompatibleReleaseDependencies(
    targetVersion: String,
    dependencyCoordinates: List<String>,
): Map<String, String> {
    val allowPrereleases = isPrereleaseVersion(targetVersion)
    val problems = linkedMapOf<String, String>()
    for (raw in dependencyCoordinates) {
        val dep = DependencyCoordinate.parse(raw)
        val ok = if (allowPrereleases) isPublishableVersion(dep.version) else isStableReleaseVersion(dep.version)
        if (!ok) {
            val reason =
                when {
                    isSnapshotVersion(dep.version) -> "is a snapshot; prepare its release first"
                    isPrereleaseVersion(dep.version) ->
                        "is a prerelease; stable release $targetVersion cannot depend on a prerelease"
                    else -> "is not a publishable release version"
                }
            problems[raw] = "dependency '${dep.name}' version ${dep.version} ($raw) $reason."
        }
    }
    return problems
}

/** Checks dependency versions without requiring the subproject itself to be ready for publication. */
@DisableCachingByDefault(because = "In-memory version check with no outputs")
abstract class CheckSnapshotDependenciesTask : DefaultTask() {

    /** Coordinates (`group:name:version`) of the subproject's project dependencies. */
    @get:Input abstract val dependencyCoordinates: ListProperty<String>

    @TaskAction
    fun check() {
        val snapshots = dependencyCoordinates.get().filter { isSnapshotVersion(DependencyCoordinate.parse(it).version) }
        if (snapshots.isNotEmpty()) {
            throw GradleException(
                "Cannot release with snapshot dependencies; prepare their releases first:\n" +
                    snapshots.joinToString("\n") { "  - $it" }
            )
        }
    }
}
