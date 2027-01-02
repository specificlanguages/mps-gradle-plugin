package com.specificlanguages.mps.internal

import com.specificlanguages.mps.MpsExtension
import java.io.File
import java.nio.file.Files
import org.gradle.api.Project
import org.gradle.api.Task
import org.gradle.api.file.FileSystemOperations
import org.gradle.api.plugins.BasePlugin
import org.gradle.api.provider.ListProperty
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
 * [mps] (`builds` and `mpsProjectDirectories`), plus any extra output directories added via [extraOutputDirectories]
 * when making modules separately, and makes `clean` depend on it.
 *
 * The standard directories are searched for when the task runs, so that the search does not make the files of the MPS
 * projects inputs of the configuration cache. Directories of subprojects are skipped, they belong to the subprojects.
 */
internal fun Project.registerCleanMpsGeneratedTask(
    mps: MpsExtension,
    extraOutputDirectories: ListProperty<File>,
    fileSystemOperations: FileSystemOperations,
) {
    val cleanMpsGeneratedTask =
        tasks.register(CLEAN_MPS_GENERATED_TASK_NAME) {
            group = LifecycleBasePlugin.BUILD_GROUP
            description =
                "Deletes directories with MPS-generated files (source_gen, source_gen.caches, " +
                    "classes_gen, test_gen, test_gen.caches) in the MPS projects of all MPS builds and " +
                    "mps.mpsProjectDirectories, plus any configured extra output directories."

            val directoriesToClean = provider {
                buildSet {
                    for (build in mps.builds) {
                        add(build.mpsProjectDirectory.get().asFile.absoluteFile.normalize())
                    }
                    for (dir in mps.mpsProjectDirectories.files) {
                        add(dir.absoluteFile.normalize())
                    }
                }
            }
            val buildDirectory = layout.buildDirectory.asFile
            // Gradle's IsolatedProject API exposes no child-project enumeration, while reading immutable `projectDir`
            // from `subprojects` is permitted under Isolated Projects.
            val subprojectDirectories = subprojects.map { it.projectDir.absoluteFile.normalize() }.toSet()
            doLast {
                val generatedDirs =
                    allGeneratedDirs(
                        directoriesToClean.get(),
                        subprojectDirectories + buildDirectory.get().absoluteFile.normalize(),
                    ) + extraOutputDirectories.get()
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
