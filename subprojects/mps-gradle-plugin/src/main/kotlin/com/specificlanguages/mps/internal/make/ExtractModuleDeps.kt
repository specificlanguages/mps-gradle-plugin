package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.internal.worker.protocol.ExtractModuleDepsRequest
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault

/**
 * Internal implementation of `updateModuleDeps` and `checkModuleDeps`, running MPS's module dependency extractor in an
 * isolated worker process.
 */
@DisableCachingByDefault(because = "Modifies or checks checked-in source-tree .deps.json files")
internal abstract class ExtractModuleDeps : MpsWorkerTask() {
    /** MPS project directories (each containing `.mps/`) whose project modules should be extracted or checked. */
    @get:Internal abstract val mpsProjectDirectories: ConfigurableFileCollection

    /** When `true`, compares extracted `.deps.json` contents against disk and fails on drift without writing files. */
    @get:Input abstract val checkOnly: Property<Boolean>

    /** Artifact roots searched for packaged modules and plugins (defaults to `mps.externalLibraryDirectories`). */
    @get:Internal abstract val artifactRoots: ConfigurableFileCollection

    @TaskAction
    fun run() {
        val projectDirs =
            mpsProjectDirectories.files.map { it.absoluteFile.normalize() }.distinct().filter { it.isDirectory }
        if (projectDirs.isEmpty()) {
            didWork = false
            return
        }
        val spec = workerSpec(artifactRoots.files)
        val request =
            ExtractModuleDepsRequest(
                /* mpsProjectDirectories = */ projectDirs.map { it.absolutePath },
                /* checkOnly = */ checkOnly.get(),
            )
        extractModuleDeps(workerExecutor, objects, spec, request)
    }
}
