package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.MakeBuildSolutions
import com.specificlanguages.mps.internal.worker.protocol.GeneratorOptions
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputFiles
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

/**
 * Internal implementation of the cacheable build solution make task (`makeBuildSolutionsUsingWorker`), registered when
 * `mps.makeModulesSeparately()` is enabled to make build solutions in the make worker.
 */
@CacheableTask
internal abstract class DefaultMakeBuildSolutionsUsingWorker : DefaultMakeTask(), MakeBuildSolutions {
    /**
     * Descriptors of the listed modules of the MPS build projects, which MPS reads when it generates the Ant build
     * scripts.
     */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val listedModuleDescriptors: ConfigurableFileCollection

    /** The Ant build scripts that the task writes. */
    @get:OutputFiles abstract val antBuildScripts: ConfigurableFileCollection

    @TaskAction fun make() = make(GeneratorOptions.DEFAULTS, javaLevel = null)
}
