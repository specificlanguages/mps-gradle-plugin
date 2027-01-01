package com.specificlanguages.buildlogic

import javax.inject.Inject
import org.gradle.api.DefaultTask
import org.gradle.api.file.ArchiveOperations
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.FileSystemOperations
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault

/**
 * Extracts the jars from `lib/` of an MPS distribution zip into [outputDirectory] so compilation tasks depend on the
 * configuration-managed archive at execution time instead of expanding `zipTree(cfg.singleFile)` at configuration time.
 */
@DisableCachingByDefault(because = "Extracts jars from a local zip archive")
abstract class ExtractMpsLibJarsTask
@Inject
constructor(
    private val archiveOperations: ArchiveOperations,
    private val fileSystemOperations: FileSystemOperations,
) : DefaultTask() {

    @get:InputFiles @get:PathSensitive(PathSensitivity.NAME_ONLY) abstract val mpsArchive: ConfigurableFileCollection

    @get:OutputDirectory abstract val outputDirectory: DirectoryProperty

    @TaskAction
    fun extract() {
        fileSystemOperations.sync {
            from(archiveOperations.zipTree(mpsArchive.singleFile)) {
                include("lib/*.jar")
                eachFile { path = name }
                includeEmptyDirs = false
            }
            into(outputDirectory)
        }
    }
}
