package com.specificlanguages.buildlogic

import java.io.File
import javax.inject.Inject
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.MapProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.SetProperty
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.TaskAction
import org.gradle.api.tasks.options.Option
import org.gradle.process.ExecOperations
import org.gradle.work.DisableCachingByDefault

/**
 * Prepares the release of one subproject: sets the target version in the subproject's `gradle.properties`, and (for a
 * stable release) updates the changelog's `Dependency updates` subsection and renames `Unreleased` to the release
 * version, then commits the changed files. The commit is meant to reach `main` through a pull request; because pull
 * requests are rebase-merged (giving the commit a new hash), the release tag is created separately by the `tagRelease`
 * task once the commit is on `main`.
 *
 * When `--prerelease=<id>` is passed, prepares `<core>-<id>` (e.g. `3.0.0-pre.1`) and leaves `CHANGELOG.md` untouched
 * so changes stay under `Unreleased` until the stable release. Without `--prerelease`, prepares the stable `<core>`
 * release (dropping `-SNAPSHOT` or promoting directly from a resting prerelease).
 *
 * Files already in their release state are left alone, so a run that was aborted halfway can be repeated.
 */
@DisableCachingByDefault(because = "Modifies release files and creates a git commit")
abstract class PrepareReleaseTask @Inject constructor(private val execOperations: ExecOperations) : DefaultTask() {

    @get:Internal abstract val subprojectName: Property<String>

    @get:Internal abstract val currentVersion: Property<String>

    @get:Option(
        option = "prerelease",
        description = "SemVer prerelease identifier (e.g. pre.1); leaves CHANGELOG.md unchanged.",
    )
    @get:Internal
    abstract val prerelease: Property<String>

    /** Coordinates (`group:name:version`) of the subproject's project dependencies. */
    @get:Internal abstract val dependencyCoordinates: ListProperty<String>

    @get:Internal abstract val changelogFile: RegularFileProperty

    @get:Internal abstract val propertiesFile: RegularFileProperty

    @get:Internal abstract val repositoryRoot: DirectoryProperty

    /** The subproject directory, relative to [repositoryRoot]. */
    @get:Internal abstract val subprojectPath: Property<String>

    /** `group:name` of the external `api`, `implementation` and `runtimeOnly` dependencies of the subproject. */
    @get:Internal abstract val directDependencies: SetProperty<String>

    /** Maps the names of the subproject's project dependencies to their directories, relative to [repositoryRoot]. */
    @get:Internal abstract val projectDependencyPaths: MapProperty<String, String>

    @TaskAction
    fun prepare() {
        val subproject = subprojectName.get()
        val current = currentVersion.get()
        val prereleaseId = prerelease.orNull
        val core = coreVersion(current)

        if (isSnapshotVersion(current)) {
            if (!isStableReleaseVersion(stripSnapshotSuffix(current))) {
                throw GradleException(
                    "Unsupported snapshot version '$current' in gradle.properties; " +
                        "use '$core-SNAPSHOT' and pass --prerelease=<id> to prepare a prerelease."
                )
            }
        } else if (!isPublishableVersion(current)) {
            throw GradleException(
                "Unsupported version '$current' in gradle.properties; " +
                    "expected '<major>.<minor>.<patch>-SNAPSHOT' or a SemVer release/prerelease version."
            )
        }

        if (prereleaseId != null && !isValidPrereleaseIdentifier(prereleaseId)) {
            throw GradleException(
                "Invalid prerelease identifier '$prereleaseId'; " +
                    "expected a SemVer 2.0.0 prerelease identifier (e.g. 'pre.1') and not ending in 'SNAPSHOT'."
            )
        }

        val version = if (prereleaseId != null) "$core-$prereleaseId" else core
        val git = Git(execOperations, repositoryRoot.get().asFile)
        val tag = "$subproject-$version"

        requirePrereleaseAboveStable(version, git.latestReleaseVersion(subproject), action = "prepare")

        if (git.tagExists(tag)) {
            throw GradleException("Tag '$tag' already exists; bump the version in gradle.properties first.")
        }

        val incompatibleDeps = incompatibleReleaseDependencies(version, dependencyCoordinates.get())
        if (incompatibleDeps.isNotEmpty()) {
            throw GradleException(
                "Cannot prepare release $version:\n" + incompatibleDeps.values.joinToString("\n") { "  - $it" }
            )
        }

        val changedFiles = mutableListOf<File>()
        if (isStableReleaseVersion(version)) {
            patchChangelog(changelogFile.get().asFile, version, dependencyUpdates(git, subproject))?.let {
                changedFiles.add(it)
            }
        }
        patchVersion(propertiesFile.get().asFile, version)?.let { changedFiles.add(it) }

        if (changedFiles.isEmpty()) {
            logger.lifecycle(
                "The files of '$subproject' are already in their $version release state; " +
                    "run tagRelease on main to create the release tag."
            )
            return
        }

        git.commitFiles(changedFiles, "chore($subproject): release $version")

        logger.lifecycle(
            "Prepared release $version of '$subproject'. Open a pull request with this commit; " +
                "after it is merged, run tagRelease on main to create the release tag."
        )
    }

    /** Dependency changes between the subproject's last release and the working tree; empty for a first release. */
    private fun dependencyUpdates(git: Git, subproject: String): List<DependencyUpdate> {
        val lastReleased = git.latestReleaseVersion(subproject) ?: return emptyList()
        val baseline = "$subproject-$lastReleased"
        val root = repositoryRoot.get().asFile
        fun current(path: String) = root.resolve(path).takeIf { it.isFile }?.readText()
        fun released(path: String) = git.readFileAtRevision(baseline, path)

        val updates = mutableListOf<DependencyUpdate>()

        val wrapper = "gradle/wrapper/gradle-wrapper.properties"
        val releasedGradle = released(wrapper)?.let(::wrapperGradleVersion)
        val currentGradle = current(wrapper)?.let(::wrapperGradleVersion)
        if (
            releasedGradle != null &&
                currentGradle != null &&
                bumpLevel(releasedGradle, currentGradle) >= ChangeLevel.MINOR
        ) {
            updates.add(
                DependencyUpdate(
                    "Gradle",
                    currentGradle,
                    "The plugin is built with this Gradle version and may not work with older ones.",
                )
            )
        }

        for ((name, path) in projectDependencyPaths.get().toSortedMap()) {
            val properties = "$path/gradle.properties"
            val currentVersion = current(properties)?.let(::propertiesVersion) ?: continue
            if (released(properties)?.let(::propertiesVersion) != currentVersion) {
                updates.add(DependencyUpdate(name, currentVersion))
            }
        }

        val lockfile = "${subprojectPath.get()}/gradle.lockfile"
        val releasedLocks = released(lockfile)?.let(::runtimeLockedVersions).orEmpty()
        val currentLocks = current(lockfile)?.let(::runtimeLockedVersions).orEmpty()
        for (dependency in directDependencies.get().sorted()) {
            val currentVersion = currentLocks[dependency] ?: continue
            if (releasedLocks[dependency] != currentVersion) {
                updates.add(DependencyUpdate(dependency, currentVersion))
            }
        }

        return updates
    }

    /**
     * Records [updates] in the changelog and renames its `Unreleased` section to [version]; returns the file if it was
     * changed. Dependency updates alone are enough to create the `Unreleased` section.
     */
    private fun patchChangelog(changelog: File, version: String, updates: List<DependencyUpdate>): File? {
        val text = changelog.readText()
        val versionHeading = versionHeadingRegex(version)
        val hasUnreleased = UNRELEASED_HEADING.containsMatchIn(text)
        return when {
            !hasUnreleased && versionHeading.containsMatchIn(text) -> null
            !hasUnreleased && updates.isEmpty() ->
                throw GradleException(
                    "$changelog has neither an 'Unreleased' section nor a '$version' section; " +
                        "document the changes before releasing."
                )
            else -> {
                updates.forEach { logger.lifecycle("Changelog dependency update: ${it.name} ${it.version}") }
                val patched = addDependencyUpdates(text, updates)
                changelog.writeText(patched.replaceFirst(UNRELEASED_HEADING, "## $version"))
                changelog
            }
        }
    }

    /** Sets the `version` property in [properties] to [version]; returns the file if it was changed. */
    private fun patchVersion(properties: File, version: String): File? {
        val text = properties.readText()
        val current =
            propertiesVersion(text) ?: throw GradleException("$properties does not declare a 'version' property.")
        if (current == version) {
            return null
        }
        properties.writeText(text.replaceFirst(VERSION_PROPERTY, "version=$version"))
        return properties
    }
}
