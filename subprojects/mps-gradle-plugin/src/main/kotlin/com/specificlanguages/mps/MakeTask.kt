package com.specificlanguages.mps

import com.specificlanguages.mps.internal.make.make
import com.specificlanguages.mps.internal.make.makeWorkerSpec
import com.specificlanguages.mps.internal.worker.protocol.GeneratorOptions
import com.specificlanguages.mps.internal.worker.protocol.MakeRequest
import de.itemis.mps.gradle.launcher.MpsBackendLauncher
import java.io.File
import javax.inject.Inject
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.Incubating
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.Directory
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.FileSystemOperations
import org.gradle.api.file.RegularFile
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.ListProperty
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
import org.gradle.jvm.toolchain.JavaLauncher
import org.gradle.process.ExecOperations
import org.gradle.work.DisableCachingByDefault
import org.gradle.workers.WorkerExecutor

/**
 * A make task: makes MPS modules in the make worker. The common type of [MakeBuildSolutions] and [MakeModuleCycle], to
 * configure all make tasks at once, for example `tasks.withType<MakeTask>().configureEach { maxHeapSize = "4g" }`.
 *
 * This type is experimental, like making modules separately (`mps.makeModulesSeparately()`): its properties may change
 * in minor releases.
 *
 * Only [javaLauncher], [maxHeapSize] and [workerDirectory] are meant to be configured by the Gradle build; the plugin
 * gives them conventions. The other properties describe what the task makes and loads, and the plugin sets those that
 * apply to the task: the `make_<module>` tasks get theirs when they are registered, and `generateBuildScripts` gets its
 * make-worker properties in Gradle projects that call `makeModulesSeparately()`. Gradle builds are not meant to create
 * tasks of these types or to subclass them.
 *
 * File inputs are fingerprinted by their paths relative to their roots, so that outputs can be taken from the build
 * cache in a checkout at another location.
 */
@DisableCachingByDefault(because = "Subclasses decide whether they are cacheable")
@Incubating
abstract class MakeTask : DefaultTask() {
    @get:Inject protected abstract val workerExecutor: WorkerExecutor

    @get:Inject protected abstract val fileSystemOperations: FileSystemOperations

    @get:Inject protected abstract val objects: ObjectFactory

    /**
     * Descriptors of the modules that the task loads, including those that it makes and those loaded from Gradle
     * project dependencies that make modules separately. Set by the plugin.
     */
    @get:InputFiles @get:PathSensitive(PathSensitivity.RELATIVE) abstract val modulesToLoad: ConfigurableFileCollection

    /** IDs of the modules to make, among the modules that [modulesToLoad] describe. Set by the plugin. */
    @get:Input abstract val moduleIds: ListProperty<String>

    /**
     * IDs of external modules that the task needs MPS to have loaded, checked when the task runs. Set by the plugin
     * once `makeModulesSeparately()` is called.
     */
    @get:Input abstract val externalModuleIds: ListProperty<String>

    /**
     * Model roots and Java libraries of the modules to make, without the directories that MPS writes. Set by the
     * plugin.
     */
    @get:InputFiles @get:PathSensitive(PathSensitivity.RELATIVE) abstract val moduleSources: ConfigurableFileCollection

    /**
     * Model roots and Java libraries of the modules that the task loads without making them, like [moduleSources]. Set
     * by the plugin.
     */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val dependencySources: ConfigurableFileCollection

    /**
     * The directories that MPS writes for the modules that the task loads without making them (classes, generated
     * sources and generation caches), and the sources and outputs of modules loaded from Gradle project dependencies
     * that make modules separately. Set by the plugin.
     */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val dependencyOutputs: ConfigurableFileCollection

    /** The directories that the task writes, deleted before MPS makes the modules. Set by the plugin. */
    @get:OutputDirectories abstract val outputDirectories: ConfigurableFileCollection

    /**
     * Normalized relative paths of extra output directories configured for each target module of this make task, keyed
     * by module ID. Included as a task input so rule changes invalidate affected tasks selectively. Set by the plugin.
     */
    @get:Input abstract val extraOutputPathsByModule: MapProperty<String, List<String>>

    /**
     * The MPS home of the make worker. Set by the plugin from `mps.mpsHome`.
     *
     * Not an input itself: [mpsDistribution] fingerprints it, so the two must describe the same MPS. The plugin sets
     * both from `mps.mpsHome`. A Gradle build that sets [mpsHome] of a task must replace its [mpsDistribution] to
     * match, with `setFrom`, or the task runs one MPS but is up to date or taken from the build cache as if it ran the
     * other.
     */
    @get:Internal("Fingerprinted by mpsDistribution") abstract val mpsHome: DirectoryProperty

    /**
     * The MPS distribution in [mpsHome], as the task's input: the archive that the MPS platform cache extracted it
     * from, a single file to fingerprint, or else the `lib`, `plugins` and `languages` directories of [mpsHome],
     * without files such as launchers that differ between operating systems. Set by the plugin together with [mpsHome],
     * except on `generateBuildScripts` in Gradle projects that don't call `makeModulesSeparately()`, where it stays
     * empty and the task doesn't track its state.
     */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val mpsDistribution: ConfigurableFileCollection

    /**
     * The artifact roots, which the make worker searches recursively for the packaged modules to load. Set by the
     * plugin to `mps.externalLibraryDirectories` and, when `makeModulesSeparately()` is called and the task references
     * external modules, the artifacts directories of Gradle project dependencies that don't call
     * `makeModulesSeparately()`.
     */
    @get:InputFiles @get:PathSensitive(PathSensitivity.RELATIVE) abstract val artifactRoots: ConfigurableFileCollection

    /**
     * Path variables. Their values are absolute paths; the files they point to are covered by other inputs. Set by the
     * plugin from `mps.pathVariables`.
     */
    @get:Internal abstract val pathVariables: MapProperty<String, File>

    /** The worker code and project-loader. Set by the plugin. */
    @get:Classpath abstract val workerClasspath: ConfigurableFileCollection

    /** The JVM of the make worker. Defaults to `mps.javaLauncher`. */
    @get:Nested abstract val javaLauncher: Property<JavaLauncher>

    /** The maximum heap size of the make worker, in the format of the JVM option `-Xmx`. Defaults to `2g`. */
    @get:Internal abstract val maxHeapSize: Property<String>

    /**
     * Base directory under which each make worker process gets an isolated `worker-<n>` subdirectory for MPS's
     * configuration, system, and log files (wiped on worker startup). Defaults to `tmp/mpsMakeWorker` in the build
     * directory.
     */
    @get:Internal abstract val workerDirectory: DirectoryProperty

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

        val spec =
            makeWorkerSpec(
                mpsHome = mpsHome.get().asFile,
                artifactRoots = artifactRoots.files,
                pathVariables = pathVariables.get(),
                workerClasspath = workerClasspath.files,
                javaLauncher = javaLauncher,
                maxHeapSize = maxHeapSize.get(),
                workerDirectory = workerDirectory.get().asFile,
            )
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

/**
 * The build solution make task, `generateBuildScripts`: makes the build solutions, which generates the Ant build
 * scripts of their MPS build projects.
 *
 * When `mps.makeModulesSeparately()` is called, this task runs in the cacheable make worker using checked-in
 * `<descriptor>.deps.json` files. Otherwise, it falls back to running the `execute-generators` build backend against
 * each MPS project in `EnvironmentKind.MPS` without requiring `.deps.json` files.
 */
@CacheableTask
@Incubating
abstract class MakeBuildSolutions : MakeTask() {
    @get:Inject protected abstract val execOperations: ExecOperations

    /**
     * Descriptors of the listed modules of the MPS build projects, which MPS reads when it generates the Ant build
     * scripts. Set by the plugin when `makeModulesSeparately()` is called.
     */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val listedModuleDescriptors: ConfigurableFileCollection

    /** The Ant build scripts that the task writes. Set by the plugin when `makeModulesSeparately()` is called. */
    @get:OutputFiles abstract val antBuildScripts: ConfigurableFileCollection

    /**
     * Whether to use the `execute-generators` backend (non-opted-in Gradle projects) instead of the make worker
     * (opted-in Gradle projects). Set by the plugin.
     */
    @get:Internal abstract val useExecuteGenerators: Property<Boolean>

    /**
     * Maps each MPS project directory to its build solution descriptors for `execute-generators`. Set by the plugin.
     */
    @get:Internal abstract val buildSolutionDescriptorsByProject: MapProperty<Directory, List<RegularFile>>

    /** Classpath of the `execute-generators` backend (non-opted-in Gradle projects). Set by the plugin. */
    @get:Classpath abstract val generateBackendClasspath: ConfigurableFileCollection

    /** Environment variables for the forked `execute-generators` JVM. */
    @get:Internal abstract val environment: MapProperty<String, String>

    /** Missing `.deps.json` files recorded during configuration. Set by the plugin. */
    @get:Internal abstract val missingDepsFiles: ListProperty<File>

    /** Whether `doNotTrackState` was called on this task when it was realized before `makeModulesSeparately()`. */
    @get:Internal internal var stateTrackingDisabled = false

    @TaskAction
    fun make() {
        val missing = missingDepsFiles.get()
        if (missing.isNotEmpty()) {
            throw GradleException(
                "Missing module deps file(s):\n" +
                    missing.joinToString("\n") { "  $it" } +
                    "\nRun './gradlew updateModuleDeps' to generate them."
            )
        }
        if (useExecuteGenerators.get()) {
            makeWithExecuteGenerators()
            return
        }
        make(GeneratorOptions.DEFAULTS, javaLevel = null)
    }

    private fun makeWithExecuteGenerators() {
        val byProject = buildSolutionDescriptorsByProject.get()
        if (byProject.isEmpty()) {
            didWork = false
            return
        }
        temporaryDir.deleteRecursively()
        val mpsHomeDir = mpsHome.get().asFile
        for ((projectDirectory, buildSolutionDescriptors) in byProject) {
            val moduleNames = buildSolutionDescriptors.map { readSolutionName(it.asFile) }.distinct()
            if (moduleNames.isEmpty()) continue
            execOperations.javaexec {
                maxHeapSize = this@MakeBuildSolutions.maxHeapSize.get()
                args("--project=${projectDirectory.asFile}", "--environment=MPS")
                for (moduleName in moduleNames) {
                    args("--module=${Regex.escape(moduleName)}")
                }
                for ((name, value) in pathVariables.get()) {
                    args("--macro=$name::$value")
                }

                classpath(objects.fileTree().from(mpsHomeDir).include("lib/**/*.jar"))
                classpath(generateBackendClasspath)
                @Suppress("USELESS_CAST")
                environment = this@MakeBuildSolutions.environment.get() as Map<String, *>
                mainClass.set("de.itemis.mps.gradle.generate.MainKt")

                MpsBackendLauncher(objects)
                    .builder()
                    .withJavaLauncher(javaLauncher)
                    .withMpsHome(mpsHomeDir)
                    .withTemporaryDirectory(temporaryDir)
                    .configure(this)
            }
        }
    }
}

private fun readSolutionName(descriptor: File): String {
    if (!descriptor.isFile) {
        throw GradleException("Build solution descriptor $descriptor does not exist.")
    }
    val factory =
        DocumentBuilderFactory.newInstance().apply {
            setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true)
            setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        }
    val root = factory.newDocumentBuilder().parse(descriptor).documentElement
    val name = root.getAttribute("name")
    val error =
        when {
            root.tagName != "solution" -> "$descriptor is not a solution descriptor (root element <${root.tagName}>)."
            name.isBlank() -> "Solution descriptor $descriptor has no name attribute."
            else -> null
        }
    if (error != null) throw GradleException(error)
    return name
}

/**
 * The make task of one module cycle of a main MPS build, `make_<module>` or `make_<module>_cycle`: makes one module, or
 * modules that depend on each other.
 *
 * This type is experimental, like making modules separately (`mps.makeModulesSeparately()`): its properties may change
 * in minor releases.
 *
 * Its outputs are the directories that MPS writes for the modules, each cached whole.
 */
@CacheableTask
@Incubating
abstract class MakeModuleCycle : MakeTask() {
    /** The generator options of the MPS build, read from its MPS build project. Set by the plugin. */
    @get:Nested abstract val generatorOptions: MakeGeneratorOptions

    /**
     * The Java language level to compile for, from the Java options of the MPS build, read from its MPS build project.
     * Set by the plugin.
     */
    @get:Input @get:Optional abstract val javaLevel: Property<String>

    @TaskAction fun make() = make(generatorOptions.toProtocol(), javaLevel.orNull)
}

/**
 * The generator options of an MPS build project, as it sets them in `BuildMps_GeneratorOptions`, or the defaults of
 * MPS's build language if it has none. The [MakeModuleCycle] tasks of an MPS build pass them to MPS like the Ant
 * `generate` task of its Ant build script.
 *
 * This type is experimental, like making modules separately (`mps.makeModulesSeparately()`): its properties may change
 * in minor releases.
 *
 * The plugin sets all properties from the MPS build project.
 */
@Incubating
abstract class MakeGeneratorOptions {
    /** Whether the generator runs in strict mode. */
    @get:Input abstract val strict: Property<Boolean>

    /** The number of generator threads; parallel generation is on when it is above 1 and [strict] is on. */
    @get:Input abstract val parallelThreads: Property<Int>

    /** Whether the generator applies transformations in place. */
    @get:Input abstract val inplace: Property<Boolean>

    /** Whether the generator hides warnings about children in a wrong role. */
    @get:Input abstract val hideWarnings: Property<Boolean>

    /** Whether the generator creates static references rather than dynamic ones. */
    @get:Input abstract val createStaticRefs: Property<Boolean>

    internal fun set(options: GeneratorOptions) {
        strict.set(options.strict())
        parallelThreads.set(options.parallelThreads())
        inplace.set(options.inplace())
        hideWarnings.set(options.hideWarnings())
        createStaticRefs.set(options.createStaticRefs())
    }

    internal fun toProtocol() =
        GeneratorOptions(
            strict.get(),
            parallelThreads.get(),
            inplace.get(),
            hideWarnings.get(),
            createStaticRefs.get(),
        )
}
