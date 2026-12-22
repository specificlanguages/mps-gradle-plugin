package com.specificlanguages.mps

import com.specificlanguages.mps.internal.make.extractModuleDeps
import com.specificlanguages.mps.internal.make.makeWorkerSpec
import com.specificlanguages.mps.internal.worker.protocol.ExtractModuleDepsRequest
import java.io.File
import javax.inject.Inject
import org.gradle.api.DefaultTask
import org.gradle.api.Incubating
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.MapProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Classpath
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.Nested
import org.gradle.api.tasks.TaskAction
import org.gradle.jvm.toolchain.JavaLauncher
import org.gradle.work.DisableCachingByDefault
import org.gradle.workers.WorkerExecutor

/**
 * Extracts or verifies checked-in `<descriptor>.deps.json` files for the MPS projects of this Gradle project by opening
 * them in `EnvironmentKind.MPS`.
 *
 * Used by the `updateModuleDeps` (`checkOnly = false`) and `checkModuleDeps` (`checkOnly = true`) tasks.
 */
@DisableCachingByDefault(because = "Modifies or checks checked-in source-tree .deps.json files")
@Incubating
abstract class ExtractModuleDeps : DefaultTask() {
    @get:Inject protected abstract val workerExecutor: WorkerExecutor

    @get:Inject protected abstract val objects: ObjectFactory

    /** MPS project directories (each containing `.mps/`) whose project modules should be extracted or checked. */
    @get:Internal abstract val mpsProjectDirectories: ListProperty<File>

    /** When `true`, compares extracted `.deps.json` contents against disk and fails on drift without writing files. */
    @get:Input abstract val checkOnly: Property<Boolean>

    /** The MPS home directory. Defaults to `mps.mpsHome`. */
    @get:Internal abstract val mpsHome: DirectoryProperty

    /** Artifact roots searched for packaged modules and plugins (defaults to `mps.externalLibraryDirectories`). */
    @get:Internal abstract val artifactRoots: ConfigurableFileCollection

    /** Path variables passed to MPS and used to shrink non-module-local paths portably. */
    @get:Internal abstract val pathVariables: MapProperty<String, File>

    /** The worker code, extractor library, and project-loader classpath. */
    @get:Classpath abstract val workerClasspath: ConfigurableFileCollection

    /** The JVM used to run MPS. Defaults to `mps.javaLauncher`. */
    @get:Nested abstract val javaLauncher: Property<JavaLauncher>

    /** Maximum heap size of the MPS worker JVM (`-Xmx`). Defaults to `2g`. */
    @get:Internal abstract val maxHeapSize: Property<String>

    /** Base directory for the worker's MPS configuration, system, and log directories. */
    @get:Internal abstract val workerDirectory: DirectoryProperty

    @TaskAction
    fun run() {
        val projectDirs =
            mpsProjectDirectories.get().map { it.absoluteFile.normalize() }.distinct().filter { it.isDirectory }
        if (projectDirs.isEmpty()) {
            didWork = false
            return
        }
        val spec =
            makeWorkerSpec(
                mpsHome = mpsHome.get().asFile,
                artifactRoots = artifactRoots.files,
                pathVariables = pathVariables.get(),
                workerClasspath = workerClasspath.files,
                javaLauncher = javaLauncher,
                maxHeapSize = maxHeapSize.get(),
                workerDirectory = workerDirectory.get().asFile,
            )
        val request =
            ExtractModuleDepsRequest(
                /* mpsProjectDirectories = */ projectDirs.map { it.absolutePath },
                /* checkOnly = */ checkOnly.get(),
            )
        extractModuleDeps(workerExecutor, objects, spec, request)
    }
}
