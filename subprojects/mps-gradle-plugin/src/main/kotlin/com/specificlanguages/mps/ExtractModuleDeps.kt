package com.specificlanguages.mps

import java.io.File
import org.gradle.api.Incubating
import org.gradle.api.Task
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.Nested
import org.gradle.jvm.toolchain.JavaLauncher

/**
 * Extracts or verifies checked-in `<descriptor>.deps.json` files for the MPS projects of this Gradle project by opening
 * them in `EnvironmentKind.MPS`.
 *
 * Used by the `updateModuleDeps` and `checkModuleDeps` tasks.
 */
@Incubating
interface ExtractModuleDeps : Task {
    /** MPS project directories (each containing `.mps/`) whose project modules should be extracted or checked. */
    @get:Internal val mpsProjectDirectories: ListProperty<File>

    /** The JVM used to run MPS. Defaults to `mps.javaLauncher`. */
    @get:Nested val javaLauncher: Property<JavaLauncher>

    /** Maximum heap size of the MPS worker JVM (`-Xmx`). Defaults to `"2g"`. */
    @get:Internal val maxHeapSize: Property<String>

    /**
     * Base directory for the worker's MPS configuration, system, and log directories. Defaults to
     * `tmp/mpsModuleDepsWorker` in the build directory.
     */
    @get:Internal val workerDirectory: DirectoryProperty
}
