package com.specificlanguages.mps.internal.make

import java.io.File
import javax.inject.Inject
import org.gradle.api.DefaultTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.MapProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Classpath
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.Nested
import org.gradle.jvm.toolchain.JavaLauncher
import org.gradle.work.DisableCachingByDefault
import org.gradle.workers.WorkerExecutor

/**
 * Base implementation for tasks that run MPS in an isolated Gradle worker process, sharing worker JVM, MPS home, path
 * variables, environment, and worker classpath wiring.
 */
@DisableCachingByDefault(because = "Subclasses decide whether they are cacheable")
internal abstract class MpsWorkerTask : DefaultTask() {
    @get:Inject protected abstract val workerExecutor: WorkerExecutor

    @get:Inject protected abstract val objects: ObjectFactory

    /** The MPS home directory. Set by the plugin from `mps.mpsHome`. */
    @get:Internal abstract val mpsHome: DirectoryProperty

    /** Path variables passed to MPS. Set by the plugin from `mps.pathVariables`. */
    @get:Internal abstract val pathVariables: MapProperty<String, File>

    /** Additional environment variables merged on top of the current process environment. */
    @get:Internal abstract val environment: MapProperty<String, String>

    /** The worker code and project-loader classpath. Set by the plugin. */
    @get:Classpath abstract val workerClasspath: ConfigurableFileCollection

    /** The JVM of the worker process. Set by the plugin from `mps.javaLauncher`. */
    @get:Nested abstract val javaLauncher: Property<JavaLauncher>

    /** The maximum heap size of the worker process (`-Xmx`). Set by the plugin from `mps.maxHeapSize`. */
    @get:Internal abstract val maxHeapSize: Property<String>

    /** Base directory under which each worker process acquires an isolated `worker-<n>` subdirectory. */
    @get:Internal abstract val workerDirectory: DirectoryProperty

    protected fun workerSpec(artifactRoots: Set<File>): MakeWorkerSpec =
        makeWorkerSpec(
            mpsHome = mpsHome.get().asFile,
            artifactRoots = artifactRoots,
            pathVariables = pathVariables.get(),
            environment = environment.get(),
            workerClasspath = workerClasspath.files,
            javaLauncher = javaLauncher,
            maxHeapSize = maxHeapSize.get(),
            workerDirectory = workerDirectory.get().asFile,
        )
}
