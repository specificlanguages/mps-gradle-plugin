package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.internal.worker.protocol.WorkerIdentity
import com.specificlanguages.mps.modelparser.JavaCompile
import com.specificlanguages.mps.modelparser.ModuleDescriptor
import org.gradle.api.DefaultTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.FileSystemOperations
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.MapProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.Sync
import org.gradle.api.tasks.TaskProvider
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.TaskAction
import org.gradle.api.tasks.UntrackedTask
import org.gradle.jvm.toolchain.JavaLauncher
import org.gradle.workers.WorkerExecutor
import java.io.File
import java.nio.file.Path
import javax.inject.Inject

/** Makes build solutions, which generates the Ant build scripts of their MPS build projects. */
@UntrackedTask(because = "The inputs of a make are not declared")
internal abstract class MakeBuildSolutions : DefaultTask() {
    @get:Inject
    protected abstract val workerExecutor: WorkerExecutor

    @get:Inject
    protected abstract val fileSystemOperations: FileSystemOperations

    @get:Inject
    protected abstract val objects: ObjectFactory

    @get:Internal
    abstract val buildSolutionDescriptors: ConfigurableFileCollection

    /**
     * Descriptors of the modules that are loaded (but not made): the project modules that the build solutions depend
     * on, build solutions of other projects, modules that they depend on.
     */
    @get:Internal
    abstract val modulesToLoad: ConfigurableFileCollection

    /** The directories that the make writes, deleted before the make. */
    @get:Internal
    abstract val outputDirectories: ConfigurableFileCollection

    @get:Internal
    abstract val mpsHome: DirectoryProperty

    /** The artifact roots: the extracted external libraries, from which the make worker loads their build solutions. */
    @get:Internal
    abstract val artifactRoots: ConfigurableFileCollection

    @get:Internal
    abstract val pathVariables: MapProperty<String, File>

    /** The worker code and project-loader. */
    @get:Internal
    abstract val workerClasspath: ConfigurableFileCollection

    @get:Internal
    abstract val javaLauncher: Property<JavaLauncher>

    @get:Internal
    abstract val maxHeapSize: Property<String>

    /** Configuration and system directories of MPS in the make worker. */
    @get:Internal
    abstract val workerDirectory: DirectoryProperty

    @TaskAction
    fun make() {
        val descriptors = buildSolutionDescriptors.files.sorted()
        if (descriptors.isEmpty()) {
            didWork = false
            return
        }

        for (descriptor in descriptors) check(descriptor.isFile) { "Build solution $descriptor does not exist." }
        // MPS skips compiling classes that look newer than their sources.
        fileSystemOperations.delete { delete(outputDirectories) }

        val spec = MakeWorkerSpec(
            identity = WorkerIdentity(
                /* mpsHome = */ mpsHome.get().asFile.absolutePath,
                /* artifactRoots = */ artifactRoots.files.map { it.absolutePath }.sorted(),
                /* pathVariables = */ pathVariables.get().mapValues { it.value.absolutePath },
            ),
            workerClasspath = workerClasspath.files,
            javaLauncher = javaLauncher,
            maxHeapSize = maxHeapSize.get(),
            workerDirectory = workerDirectory.get().asFile,
        )
        make(workerExecutor, objects, spec, descriptors, modulesToLoad.files.sorted())
    }
}

/**
 * The directories a make of [buildSolution] writes: `source_gen` and `source_gen.caches` in the module directory, and
 * the classes directory if MPS compiles the solution, which is `classes_gen` unless the Java facet sets another.
 */
internal fun outputDirectoriesOf(buildSolution: ModuleDescriptor): List<Path> {
    val moduleDirectory = buildSolution.moduleDirectory()
    val classes = buildSolution.classesDirectory().orElse(moduleDirectory.resolve("classes_gen"))
    return listOfNotNull(
        moduleDirectory.resolve("source_gen"),
        moduleDirectory.resolve("source_gen.caches"),
        classes.takeIf { buildSolution.javaCompile() == JavaCompile.MPS },
    )
}
