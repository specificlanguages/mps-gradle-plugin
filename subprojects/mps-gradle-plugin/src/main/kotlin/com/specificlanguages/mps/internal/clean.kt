package com.specificlanguages.mps.internal

import com.specificlanguages.mps.MpsBuild
import java.io.File
import java.nio.file.Files
import org.gradle.api.DomainObjectCollection
import org.gradle.api.Project
import org.gradle.api.Task
import org.gradle.api.file.FileSystemOperations
import org.gradle.api.plugins.BasePlugin
import org.gradle.language.base.plugins.LifecycleBasePlugin

private const val CLEAN_MPS_GENERATED_TASK_NAME = "cleanMpsGenerated"

/**
 * Makes this task, which writes into directories that the clean tasks delete, run after `clean` and `cleanMpsGenerated`
 * when they run together. `cleanMpsGenerated` does not declare the directories it deletes, and Ant tasks declare no
 * outputs, so Gradle would not otherwise keep the clean tasks from running at the same time.
 */
internal fun Task.mustRunAfterCleanTasks() {
    mustRunAfter(BasePlugin.CLEAN_TASK_NAME, CLEAN_MPS_GENERATED_TASK_NAME)
}

/**
 * Registers the `cleanMpsGenerated` task, which deletes the directories with MPS-generated files in the MPS projects of
 * [mpsBuilds], and makes `clean` depend on it.
 *
 * The directories are searched for when the task runs, so that the search does not make the files of the MPS projects
 * inputs of the configuration cache. Directories of subprojects are skipped, they belong to the subprojects.
 */
internal fun Project.registerCleanMpsGeneratedTask(
    mpsBuilds: DomainObjectCollection<MpsBuild>,
    fileSystemOperations: FileSystemOperations,
) {
    val cleanMpsGeneratedTask =
        tasks.register(CLEAN_MPS_GENERATED_TASK_NAME) {
            group = LifecycleBasePlugin.BUILD_GROUP
            description =
                "Deletes directories with MPS-generated files (source_gen, source_gen.caches, " +
                    "classes_gen, test_gen, test_gen.caches) in the MPS projects of all MPS builds."

            val mpsProjectDirectories = provider { mpsBuilds.map { it.mpsProjectDirectory.get().asFile }.toSet() }
            val buildDirectory = layout.buildDirectory.asFile
            val subprojectDirectories = subprojects.map { it.projectDir }.toSet()
            doLast {
                val generatedDirs =
                    allGeneratedDirs(
                        mpsProjectDirectories.get(),
                        subprojectDirectories + buildDirectory.get(),
                    )
                fileSystemOperations.delete { delete(generatedDirs) }
            }
        }

    tasks.named(BasePlugin.CLEAN_TASK_NAME) {
        dependsOn(cleanMpsGeneratedTask)
    }
}

/**
 * Finds directories with MPS-generated files under [roots]. Does not follow symbolic links and does not descend into
 * hidden directories or [excludedDirs].
 */
private fun allGeneratedDirs(roots: Set<File>, excludedDirs: Set<File>): Set<File> {
    val dirsToFind = arrayOf("source_gen", "source_gen.caches", "classes_gen", "test_gen", "test_gen.caches")
    val result = mutableSetOf<File>()
    val stack = roots.toMutableList()

    while (stack.isNotEmpty()) {
        val top = stack.removeAt(stack.size - 1)
        val files = top.listFiles() ?: continue

        val dirs = files.filter { file ->
            !file.name.startsWith(".") &&
                file !in excludedDirs &&
                !Files.isSymbolicLink(file.toPath()) &&
                file.isDirectory
        }
        for (dir in dirs) {
            if (dir.name in dirsToFind) {
                result.add(dir)
            } else {
                stack.add(dir)
            }
        }
    }

    return result
}
