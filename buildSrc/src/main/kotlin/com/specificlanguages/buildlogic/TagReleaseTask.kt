package com.specificlanguages.buildlogic

import javax.inject.Inject
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.TaskAction
import org.gradle.process.ExecOperations
import org.gradle.work.DisableCachingByDefault

/**
 * Creates the `<subproject>-<version>` release tag on `main` after the release commit made by `prepareRelease` has been
 * merged. Tagging is separate from preparation because pull requests are rebase-merged: the merged commit has a
 * different hash than the one created locally, so the tag can only be created once the commit is on `main`. Pushing the
 * tag (which triggers the publish workflow) is left to the caller.
 */
@DisableCachingByDefault(because = "Creates a git tag in the local repository")
abstract class TagReleaseTask @Inject constructor(private val execOperations: ExecOperations) : DefaultTask() {

    @get:Internal abstract val subprojectName: Property<String>

    @get:Internal abstract val currentVersion: Property<String>

    @get:Internal abstract val changelogFile: RegularFileProperty

    @get:Internal abstract val repositoryRoot: DirectoryProperty

    @TaskAction
    fun tag() {
        val subproject = subprojectName.get()
        val version = currentVersion.get()
        val git = Git(execOperations, repositoryRoot.get().asFile)
        val tag = "$subproject-$version"

        requirePublishableVersion(
            version,
            snapshotMessage =
                "'$subproject' is at snapshot version $version; run prepareRelease and merge its commit first.",
            invalidPrefix = "'$subproject' has invalid release version",
        )
        requirePrereleaseAboveStable(version, git.latestReleaseVersion(subproject), action = "tag")
        if (git.tagExists(tag)) {
            throw GradleException("Tag '$tag' already exists; bump the version in gradle.properties first.")
        }
        val branch = git.currentBranch()
        if (branch != "main") {
            throw GradleException(
                "Release tags must be created on 'main' (currently on '$branch') so that they point at the " +
                    "rebase-merged release commit."
            )
        }
        if (isStableReleaseVersion(version)) {
            val changelog = changelogFile.get().asFile
            if (!changelog.readText().contains(versionHeadingRegex(version))) {
                throw GradleException(
                    "$changelog has no '$version' section; run prepareRelease and merge its commit first."
                )
            }
        }

        git.createAnnotatedTag(tag, "$subproject $version")

        logger.lifecycle("Created tag $tag. Publish the release by pushing it: git push origin $tag")
    }
}
