package com.specificlanguages.mps.internal.make

import java.io.File
import java.util.concurrent.Callable
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.Task
import org.gradle.api.file.FileCollection
import org.gradle.api.tasks.TaskProvider

/**
 * Guards task dependencies and file inputs with the internal `requireModuleDeps` task: when checked-in
 * `<descriptor>.deps.json` files were missing during configuration, guarded dependencies resolve only to
 * `requireModuleDeps` and guarded file inputs resolve to empty so failing tasks do not run `setup`,
 * `resolveMpsLibraries`, or tasks of Gradle project dependencies first.
 */
internal class MissingDepsGuard(
    private val moduleDepsReader: ModuleDepsReader,
    private val requireModuleDepsTask: TaskProvider<Task>,
) {
    /** Resolves to `requireModuleDeps` when `.deps.json` files are missing, or to [dependencies] otherwise. */
    fun orElse(dependencies: () -> List<TaskProvider<out Task>>): Callable<List<TaskProvider<out Task>>> = Callable {
        if (moduleDepsReader.missingDepsFiles.isNotEmpty()) listOf(requireModuleDepsTask) else dependencies()
    }

    /** Resolves to `requireModuleDeps` when `.deps.json` files are missing, or to [dependency] otherwise. */
    fun orElse(dependency: TaskProvider<out Task>): Callable<List<TaskProvider<out Task>>> = orElse {
        listOf(dependency)
    }

    /** Resolves to [files] when no `.deps.json` files are missing, or to empty otherwise. */
    fun onlyWhenDepsPresent(files: FileCollection): Callable<Any> = Callable {
        if (moduleDepsReader.missingDepsFiles.isEmpty()) files else emptyList<Any>()
    }
}

/** Registers the internal `requireModuleDeps` task and returns a [MissingDepsGuard] backed by [moduleDepsReader]. */
internal fun Project.registerMissingDepsGuard(moduleDepsReader: ModuleDepsReader): MissingDepsGuard {
    val requireModuleDepsTask =
        tasks.register("requireModuleDeps") {
            description = "Fails when checked-in <descriptor>.deps.json files were missing during configuration."
            val missingDepsFiles =
                objects
                    .listProperty(File::class.java)
                    .convention(providers.provider { moduleDepsReader.missingDepsFiles })
            doLast {
                val missing = missingDepsFiles.get()
                if (missing.isNotEmpty()) {
                    throw GradleException(
                        "Missing module deps file(s):\n" +
                            missing.joinToString("\n") { "  $it" } +
                            "\nRun './gradlew updateModuleDeps' to generate them."
                    )
                }
            }
        }
    return MissingDepsGuard(moduleDepsReader, requireModuleDepsTask)
}
