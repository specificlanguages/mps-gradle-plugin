package com.specificlanguages.mps

import org.gradle.api.Incubating
import org.gradle.api.Task

/**
 * A make task: makes MPS modules in the make worker (`makeBuildSolutionsUsingWorker` and `make_<module>` /
 * `make_<module>_cycle` tasks). Use this type to target all make tasks at once, for example
 * `tasks.withType<MakeTask>().configureEach { ... }`.
 *
 * Worker JVM settings ([MpsExtension.javaLauncher], [MpsExtension.maxHeapSize], and [MpsExtension.environment]) are
 * configured once on [MpsExtension] so make tasks share make worker processes uniformly.
 *
 * This type is experimental, like making modules separately (`mps.makeModulesSeparately()`).
 */
@Incubating interface MakeTask : Task
