package com.specificlanguages.mps

import org.gradle.api.Incubating
import org.gradle.api.Task
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.Nested
import org.gradle.jvm.toolchain.JavaLauncher

/**
 * A make task: makes MPS modules in the make worker. The common type of [MakeBuildSolutions] and [MakeModuleCycle], to
 * configure all make tasks at once, for example `tasks.withType<MakeTask>().configureEach { maxHeapSize = "4g" }`.
 *
 * This type is experimental, like making modules separately (`mps.makeModulesSeparately()`): its properties may change
 * in minor releases.
 *
 * Keep [javaLauncher], [maxHeapSize], and [workerDirectory] uniform across [MakeTask] instances so tasks share the same
 * make worker processes.
 */
@Incubating
interface MakeTask : Task {
    /** The JVM of the make worker. Defaults to `mps.javaLauncher`. */
    @get:Nested val javaLauncher: Property<JavaLauncher>

    /** The maximum heap size of the make worker, in the format of the JVM option `-Xmx`. Defaults to `"2g"`. */
    @get:Internal val maxHeapSize: Property<String>

    /**
     * Base directory under which each make worker process gets an isolated `worker-<n>` subdirectory for MPS's
     * configuration, system, and log files (wiped on worker startup). Defaults to `tmp/mpsMakeWorker` in the build
     * directory.
     */
    @get:Internal val workerDirectory: DirectoryProperty
}

/**
 * The build solution make task, `generateBuildScripts`: makes the build solutions, which generates the Ant build
 * scripts of their MPS build projects.
 *
 * When `mps.makeModulesSeparately()` is called, this task runs in the cacheable make worker using checked-in
 * `<descriptor>.deps.json` files. Otherwise, it falls back to running the `execute-generators` build backend against
 * each MPS project in `EnvironmentKind.MPS` without requiring `.deps.json` files.
 */
@Incubating interface MakeBuildSolutions : MakeTask

/**
 * The make task of one module cycle of an MPS build, `make_<module>` or `make_<module>_cycle`: makes one module, or
 * modules that depend on each other.
 *
 * This type is experimental, like making modules separately (`mps.makeModulesSeparately()`): its properties may change
 * in minor releases.
 *
 * Its outputs are the directories that MPS writes for the modules, each cached whole.
 */
@Incubating interface MakeModuleCycle : MakeTask
