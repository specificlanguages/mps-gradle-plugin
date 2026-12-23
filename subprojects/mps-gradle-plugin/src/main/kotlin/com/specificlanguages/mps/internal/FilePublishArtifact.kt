package com.specificlanguages.mps.internal

import java.io.File
import java.util.Date
import org.gradle.api.artifacts.PublishArtifact
import org.gradle.api.tasks.TaskDependency

/**
 * A secondary-variant artifact wrapping an existing file or directory [file] with artifact type [type] and task
 * dependencies [buildDependencies]. Used by variants added lazily through `addAllLater`.
 */
internal class FilePublishArtifact(
    private val file: File,
    private val type: String,
    private val buildDependencies: TaskDependency,
) : PublishArtifact {
    override fun getName(): String = file.nameWithoutExtension.ifEmpty { file.name }

    override fun getExtension(): String = file.extension

    override fun getType(): String = type

    override fun getClassifier(): String? = null

    override fun getFile(): File = file

    override fun getDate(): Date? = null

    override fun getBuildDependencies(): TaskDependency = buildDependencies
}
