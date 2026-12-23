package com.specificlanguages.buildlogic

import javax.inject.Inject
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.process.ExecOperations
import org.gradle.work.DisableCachingByDefault

/**
 * Fails if the version bump declared for this subproject is smaller than the change to its public API requires.
 *
 * The baseline is the subproject's last release tag (`<subproject>-<version>`); its public API is the
 * binary-compatibility-validator `.api` dump committed at that tag. Comparing it against the current `.api` dump yields
 * the required change level, which is checked against the actual `baseline -> current` bump.
 */
@DisableCachingByDefault(because = "Compares against git tags in the local repository")
abstract class ApiCompatibilityCheckTask @Inject constructor(private val execOperations: ExecOperations) :
    DefaultTask() {

    @get:Input abstract val subprojectName: Property<String>

    @get:Input abstract val targetVersion: Property<String>

    @get:InputFiles @get:PathSensitive(PathSensitivity.NONE) abstract val currentApiFile: ConfigurableFileCollection

    /** Path of the `.api` dump relative to the repository root, used to read the baseline from a git tag. */
    @get:Input abstract val apiFilePath: Property<String>

    @get:Internal abstract val repositoryRoot: DirectoryProperty

    @TaskAction
    fun check() {
        val subproject = subprojectName.get()
        val git = Git(execOperations, repositoryRoot.get().asFile)

        val baselineVersion = git.latestReleaseVersion(subproject)
        if (baselineVersion == null) {
            logger.lifecycle("No released baseline for '$subproject'; skipping API compatibility check.")
            return
        }

        val baselineApi = git.readFileAtRevision("$subproject-$baselineVersion", apiFilePath.get()).orEmpty()
        val currentApi = currentApiFile.files.singleOrNull()?.takeIf { it.exists() }?.readText().orEmpty()

        val required = requiredLevelFromApiDiff(baselineApi, currentApi)
        val actual = bumpLevel(baselineVersion, targetVersion.get())
        if (actual.ordinal < required.ordinal) {
            val actualText = if (actual == ChangeLevel.NONE) "no bump" else "only a ${actual.name.lowercase()} bump"
            throw GradleException(
                "API compatibility check for '$subproject': changes since $baselineVersion require a " +
                    "${required.name.lowercase()} version bump, but $baselineVersion -> ${targetVersion.get()} " +
                    "is $actualText."
            )
        }
    }
}
