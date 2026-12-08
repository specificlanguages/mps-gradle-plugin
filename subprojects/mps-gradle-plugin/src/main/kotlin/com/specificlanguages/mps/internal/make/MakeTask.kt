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
import org.gradle.api.tasks.OutputFiles
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault
import org.gradle.jvm.toolchain.JavaLauncher
import org.gradle.workers.WorkerExecutor
import java.io.File
import java.nio.file.Path
import javax.inject.Inject

/**
 * A make task: makes MPS modules in a make worker. What [MakeBuildSolutions] and [MakeModuleCycle] share.
 *
 * File inputs are fingerprinted by their paths relative to their roots, so that outputs can be taken from the build
 * cache in a checkout at another location.
 */
@DisableCachingByDefault(because = "Subclasses decide whether they are cacheable")
internal abstract class MakeTask : DefaultTask() {
    @get:Inject
    protected abstract val workerExecutor: WorkerExecutor

    @get:Inject
    protected abstract val fileSystemOperations: FileSystemOperations

    @get:Inject
    protected abstract val objects: ObjectFactory

    /** Descriptors of the modules that the task loads without making them. */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val modulesToLoad: ConfigurableFileCollection

    /** Model roots and Java libraries of the modules to make, without the directories that MPS writes. */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val moduleSources: ConfigurableFileCollection

    /** Model roots and Java libraries of [modulesToLoad], like [moduleSources]. */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val dependencySources: ConfigurableFileCollection

    /** The directories that MPS writes for [modulesToLoad]: classes, generated sources and generation caches. */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val dependencyOutputs: ConfigurableFileCollection

    /**
     * The directories that the task writes, by name: the module name and the path relative to the module directory.
     * They are also [outputDirectories], deleted before MPS makes the modules.
     */
    @get:OutputDirectories
    abstract val namedOutputDirectories: MapProperty<String, File>

    /** The directories that the task writes, deleted before MPS makes the modules. */
    @get:Internal
    abstract val outputDirectories: ConfigurableFileCollection

    @get:Internal("Fingerprinted by mpsDistribution")
    abstract val mpsHome: DirectoryProperty

    /**
     * The MPS distribution in [mpsHome]: the archive it was extracted from, or the `lib`, `plugins` and `languages`
     * directories of an MPS home set by the build.
     */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val mpsDistribution: ConfigurableFileCollection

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

/**
 * Makes build solutions, which generates the Ant build scripts of their MPS build projects.
 *
 * Its inputs and outputs are declared only in projects that call `makeModulesSeparately()`, because declaring the
 * build scripts means reading the build models; elsewhere the task doesn't track its state.
 */
@CacheableTask
internal abstract class MakeBuildSolutions : MakeTask() {
    /** Descriptors of the build solutions to make. */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val buildSolutionDescriptors: ConfigurableFileCollection

    /** Descriptors of the modules that the build projects list, which MPS reads when it generates the build scripts. */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val buildModuleDescriptors: ConfigurableFileCollection

    /**
     * The Ant build scripts that the task writes, by name: the build solution name and the build project name. They
     * are deleted before MPS makes the build solutions.
     */
    @get:OutputFiles
    abstract val namedBuildScripts: MapProperty<String, File>

    @TaskAction
    fun make() {
        val descriptors = buildSolutionDescriptors.files.sorted()
        if (descriptors.isEmpty()) {
            didWork = false
            return
        }
        fileSystemOperations.delete { delete(namedBuildScripts.get().values) }
        make(descriptors, GeneratorOptions.DEFAULTS, javaLevel = null)
    }
}

/**
 * The make task of one module cycle of a build: one module, or modules that depend on each other.
 *
 * Its outputs are the directories that MPS writes for the modules, each cached whole.
 */
@CacheableTask
internal abstract class MakeModuleCycle : MakeTask() {
    /** Descriptors of the modules to make. */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val moduleDescriptors: ConfigurableFileCollection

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
 * The directories that MPS writes when it makes [module], where MPS puts them, each with a `.caches` sibling unless
 * noted:
 * - the output root (`source_gen` by default) if the module has a Java facet;
 * - the classes directory, without a sibling, if MPS compiles the module;
 * - the output directory of the plain text facet;
 * - the output directory of the documentation facet, which holds its own caches;
 * - the output directory of the tests facet.
 */
internal fun outputDirectoriesOf(module: ModuleDescriptor): List<Path> {
    fun withCaches(directory: Path?) =
        listOfNotNull(directory, directory?.resolveSibling("${directory.fileName}.caches"))
    val javaFacet = module.javaFacet()
    val sources = withCaches(module.outputRoot()?.takeIf { javaFacet != null })
    val classes = listOfNotNull(javaFacet?.takeIf { it.compile() == JavaCompile.MPS }?.classesDirectory())
    val plainText = withCaches(module.plainTextFacet()?.outputDirectory())
    val documentation = listOfNotNull(module.documentationFacet()?.outputDirectory())
    val tests = withCaches(module.testsFacet()?.outputDirectory())
    return (sources + classes + plainText + documentation + tests).distinct()
}

/** [outputDirectoriesOf] [module] by name: the module name and the path relative to the module directory. */
internal fun namedOutputDirectoriesOf(module: ModuleDescriptor): Map<String, File> =
    outputDirectoriesOf(module).associate { directory ->
        val relativePath = module.moduleDirectory().relativize(directory).joinToString("/")
        "${module.name()}/$relativePath" to directory.toFile()
    }
