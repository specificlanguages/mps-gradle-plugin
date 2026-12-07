package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.internal.worker.protocol.GeneratorOptions
import com.specificlanguages.mps.internal.worker.protocol.MakeRequest
import com.specificlanguages.mps.internal.worker.protocol.WorkerIdentity
import com.specificlanguages.mps.modelparser.JavaCompile
import com.specificlanguages.mps.modelparser.ModuleDescriptor
import com.specificlanguages.mps.modelparser.ModuleKind
import org.gradle.api.DefaultTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.FileSystemOperations
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.MapProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.TaskAction
import org.gradle.api.tasks.UntrackedTask
import org.gradle.jvm.toolchain.JavaLauncher
import org.gradle.workers.WorkerExecutor
import java.io.File
import java.nio.file.Path
import javax.inject.Inject

/** A make of MPS modules in a make worker: what [MakeBuildSolutions] and [MpsModuleMake] share. */
@UntrackedTask(because = "The inputs of a make are not declared")
internal abstract class MpsMake : DefaultTask() {
    @get:Inject
    protected abstract val workerExecutor: WorkerExecutor

    @get:Inject
    protected abstract val fileSystemOperations: FileSystemOperations

    @get:Inject
    protected abstract val objects: ObjectFactory

    /** Descriptors of the modules that the make loads without making them. */
    @get:Internal
    abstract val modulesToLoad: ConfigurableFileCollection

    /** The directories that the make writes, deleted before the make. */
    @get:Internal
    abstract val outputDirectories: ConfigurableFileCollection

    @get:Internal
    abstract val mpsHome: DirectoryProperty

    /** The artifact roots: the extracted external libraries, from which the make worker loads their modules. */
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

    /** Makes the modules with descriptor files [modules] after deleting [outputDirectories]. */
    protected fun make(modules: List<File>, generatorOptions: GeneratorOptions, javaLevel: String?) {
        for (descriptor in modules) check(descriptor.isFile) { "Module descriptor $descriptor does not exist." }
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
        val request = MakeRequest(
            /* modules = */ modules.map { it.absolutePath },
            /* dependencies = */ modulesToLoad.files.sorted().map { it.absolutePath },
            /* generatorOptions = */ generatorOptions,
            /* javaLevel = */ javaLevel,
        )
        make(workerExecutor, objects, spec, request)
    }
}

/** Makes build solutions, which generates the Ant build scripts of their MPS build projects. */
@UntrackedTask(because = "The inputs of a make are not declared")
internal abstract class MakeBuildSolutions : MpsMake() {
    @get:Internal
    abstract val buildSolutionDescriptors: ConfigurableFileCollection

    @TaskAction
    fun make() {
        val descriptors = buildSolutionDescriptors.files.sorted()
        if (descriptors.isEmpty()) {
            didWork = false
            return
        }
        make(descriptors, GeneratorOptions.DEFAULTS, javaLevel = null)
    }
}

/** Makes the modules of one module cycle of a build: one module, or modules that depend on each other. */
@UntrackedTask(because = "The inputs of a make are not declared")
internal abstract class MpsModuleMake : MpsMake() {
    /** Descriptors of the modules to make. */
    @get:Internal
    abstract val moduleDescriptors: ConfigurableFileCollection

    /** The generator options of the build. */
    @get:Internal
    abstract val generatorOptions: Property<GeneratorOptions>

    /** The Java language level to compile for, from the Java options of the build. */
    @get:Internal
    abstract val javaLevel: Property<String>

    @TaskAction
    fun make() = make(moduleDescriptors.files.sorted(), generatorOptions.get(), javaLevel.orNull)
}

/**
 * The directories a make of [module] writes, by the defaults of MPS: the classes directory is `classes_gen` in the
 * module directory (`generator/classes_gen` for a generator) unless the Java facet sets another, and `source_gen`,
 * `source_gen.caches` and, with the tests facet, `test_gen` and `test_gen.caches` are next to it (for a language or a
 * solution, in the module directory). The classes directory is included only if MPS compiles the module.
 */
internal fun outputDirectoriesOf(module: ModuleDescriptor): List<Path> {
    val moduleDirectory = module.moduleDirectory()
    val classes = module.classesDirectory().orElseGet {
        if (module.kind() == ModuleKind.GENERATOR) moduleDirectory.resolve("generator/classes_gen")
        else moduleDirectory.resolve("classes_gen")
    }
    val parent = if (module.kind() == ModuleKind.GENERATOR) classes.parent else moduleDirectory
    val tests = if (module.hasTestsFacet()) listOf("test_gen", "test_gen.caches") else emptyList()
    return listOfNotNull(classes.takeIf { module.javaCompile() == JavaCompile.MPS }) +
            (listOf("source_gen", "source_gen.caches") + tests).map(parent::resolve)
}
