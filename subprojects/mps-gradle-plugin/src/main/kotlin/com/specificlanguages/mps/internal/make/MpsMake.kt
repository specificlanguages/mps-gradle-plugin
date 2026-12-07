package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.internal.worker.protocol.GeneratorOptions
import com.specificlanguages.mps.internal.worker.protocol.MakeRequest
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
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Classpath
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.Nested
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.OutputDirectories
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.api.tasks.UntrackedTask
import org.gradle.work.DisableCachingByDefault
import org.gradle.jvm.toolchain.JavaLauncher
import org.gradle.workers.WorkerExecutor
import java.io.File
import java.nio.file.Path
import javax.inject.Inject

/**
 * A make of MPS modules in a make worker: what [MakeBuildSolutions] and [MpsModuleMake] share.
 *
 * File inputs are fingerprinted by their paths relative to their roots, so that outputs can be taken from the build
 * cache in a checkout at another location.
 */
@DisableCachingByDefault(because = "Subclasses decide whether their makes are cacheable")
internal abstract class MpsMake : DefaultTask() {
    @get:Inject
    protected abstract val workerExecutor: WorkerExecutor

    @get:Inject
    protected abstract val fileSystemOperations: FileSystemOperations

    @get:Inject
    protected abstract val objects: ObjectFactory

    /** Descriptors of the modules that the make loads without making them. */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val modulesToLoad: ConfigurableFileCollection

    /** The directories that the make writes, deleted before the make. */
    @get:Internal
    abstract val outputDirectories: ConfigurableFileCollection

    @get:Internal("Fingerprinted by the mpsDistribution of a module make")
    abstract val mpsHome: DirectoryProperty

    /** The artifact roots: the extracted external libraries, from which the make worker loads their modules. */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val artifactRoots: ConfigurableFileCollection

    /** Path variables. Their values are absolute paths; the files they point to are covered by other inputs. */
    @get:Internal
    abstract val pathVariables: MapProperty<String, File>

    /** The worker code and project-loader. */
    @get:Classpath
    abstract val workerClasspath: ConfigurableFileCollection

    @get:Nested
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
@UntrackedTask(because = "The models of the build solutions and the build scripts they generate are not declared")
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

/**
 * Makes the modules of one module cycle of a build: one module, or modules that depend on each other.
 *
 * Its outputs are the directories that MPS writes for the modules, each cached whole.
 */
@CacheableTask
internal abstract class MpsModuleMake : MpsMake() {
    /** Descriptors of the modules to make. */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val moduleDescriptors: ConfigurableFileCollection

    /** Model roots and Java libraries of the modules to make, without the directories that makes write. */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val moduleSources: ConfigurableFileCollection

    /** Model roots and Java libraries of [modulesToLoad], like [moduleSources]. */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val dependencySources: ConfigurableFileCollection

    /** The directories that makes write for [modulesToLoad]: classes, generated sources and generation caches. */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val dependencyOutputs: ConfigurableFileCollection

    /**
     * The MPS distribution in [mpsHome]: the archive it was extracted from, or the `lib` and `plugins` directories of
     * an MPS home set by the build.
     */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val mpsDistribution: ConfigurableFileCollection

    /**
     * The directories that the make writes, by name: the module name and the path relative to the module directory.
     * They are also [outputDirectories], deleted before the make.
     */
    @get:OutputDirectories
    abstract val namedOutputDirectories: MapProperty<String, File>

    /** The generator options of the build. */
    @get:Input
    abstract val generatorOptions: Property<GeneratorOptions>

    /** The Java language level to compile for, from the Java options of the build. */
    @get:Input
    @get:Optional
    abstract val javaLevel: Property<String>

    @TaskAction
    fun make() = make(moduleDescriptors.files.sorted(), generatorOptions.get(), javaLevel.orNull)
}

/**
 * The directories a make of [module] writes, where MPS puts them: the output root (`source_gen` by default) and its
 * `.caches` sibling; the classes directory if MPS compiles the module; and the tests output directory of the tests
 * facet and its `.caches` sibling.
 */
internal fun outputDirectoriesOf(module: ModuleDescriptor): List<Path> {
    fun withCaches(directory: Path) = listOf(directory, directory.resolveSibling("${directory.fileName}.caches"))
    val sources = module.outputRoot()?.let(::withCaches).orEmpty()
    val classes = listOfNotNull(module.javaFacet()?.takeIf { it.compile() == JavaCompile.MPS }?.classesDirectory())
    val tests = module.testsFacet()?.let { withCaches(it.outputDirectory()) }.orEmpty()
    return (sources + classes + tests).distinct()
}

/** [outputDirectoriesOf] [module] by name: the module name and the path relative to the module directory. */
internal fun namedOutputDirectoriesOf(module: ModuleDescriptor): Map<String, File> =
    outputDirectoriesOf(module).associate { directory ->
        val relativePath = module.moduleDirectory().relativize(directory).joinToString("/")
        "${module.name()}/$relativePath" to directory.toFile()
    }
