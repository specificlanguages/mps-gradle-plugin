package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.MakeTask
import com.specificlanguages.mps.internal.worker.protocol.GeneratorOptions
import com.specificlanguages.mps.internal.worker.protocol.MakeRequest
import javax.inject.Inject
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.FileSystemOperations
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.MapProperty
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputDirectories
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.work.DisableCachingByDefault

/**
 * Internal base implementation of [MakeTask], declaring the plugin-managed inputs and outputs shared by
 * [DefaultMakeBuildSolutions] and [DefaultMakeModuleCycle] and submitting make requests to the make worker.
 */
@DisableCachingByDefault(because = "Subclasses decide whether they are cacheable")
internal abstract class DefaultMakeTask : DefaultMpsWorkerTask(), MakeTask {
    @get:Inject protected abstract val fileSystemOperations: FileSystemOperations

    /**
     * Descriptors of the modules that the task loads, including those that it makes and those loaded from Gradle
     * project dependencies that make modules separately.
     */
    @get:InputFiles @get:PathSensitive(PathSensitivity.RELATIVE) abstract val modulesToLoad: ConfigurableFileCollection

    /** IDs of the modules to make, among the modules that [modulesToLoad] describe. */
    @get:Input abstract val moduleIds: ListProperty<String>

    /**
     * IDs of external modules that the task needs MPS to have loaded, checked when the task runs. Set once
     * `makeModulesSeparately()` is called.
     */
    @get:Input abstract val externalModuleIds: ListProperty<String>

    /** Model roots and Java libraries of the modules to make, without the directories that MPS writes. */
    @get:InputFiles @get:PathSensitive(PathSensitivity.RELATIVE) abstract val moduleSources: ConfigurableFileCollection

    /** Model roots and Java libraries of the modules that the task loads without making them, like [moduleSources]. */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val dependencySources: ConfigurableFileCollection

    /**
     * The directories that MPS writes for the modules that the task loads without making them (classes, generated
     * sources and generation caches), and the sources and outputs of modules loaded from Gradle project dependencies
     * that make modules separately.
     */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val dependencyOutputs: ConfigurableFileCollection

    /** The directories that the task writes, deleted before MPS makes the modules. */
    @get:OutputDirectories abstract val outputDirectories: ConfigurableFileCollection

    /**
     * Normalized relative paths of extra output directories configured for each target module of this make task, keyed
     * by module ID. Included as a task input so rule changes invalidate affected tasks selectively.
     */
    @get:Input abstract val extraOutputPathsByModule: MapProperty<String, List<String>>

    /**
     * The MPS distribution in [mpsHome], as the task's input: the archive that the MPS platform cache extracted it
     * from, a single file to fingerprint, or else the `lib`, `plugins` and `languages` directories of [mpsHome],
     * without files such as launchers that differ between operating systems.
     */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val mpsDistribution: ConfigurableFileCollection

    /** The artifact roots, which the make worker searches recursively for the packaged modules to load. */
    @get:InputFiles @get:PathSensitive(PathSensitivity.RELATIVE) abstract val artifactRoots: ConfigurableFileCollection

    /**
     * Checks that every descriptor file in [modulesToLoad] exists, then loads them and makes the modules among them
     * with the IDs in [moduleIds], after deleting [outputDirectories], and ensures [outputDirectories] exist once MPS
     * succeeds. Does nothing after the descriptor check if [moduleIds] is empty.
     */
    internal fun make(generatorOptions: GeneratorOptions, javaLevel: String?) {
        val descriptors = modulesToLoad.files.sorted()
        for (descriptor in descriptors) check(descriptor.isFile) { "Module descriptor $descriptor does not exist." }
        val ids = moduleIds.get()
        if (ids.isEmpty()) {
            didWork = false
            return
        }
        // MPS skips compiling classes that look newer than their sources.
        fileSystemOperations.delete { delete(outputDirectories) }

        val spec = workerSpec(artifactRoots.files)
        val request =
            MakeRequest(
                /* descriptors = */ descriptors.map { it.absolutePath },
                /* moduleIds = */ ids,
                /* externalModuleIds = */ externalModuleIds.get(),
                /* generatorOptions = */ generatorOptions,
                /* javaLevel = */ javaLevel,
            )
        make(workerExecutor, objects, spec, request, outputDirectories.files)
    }
}
