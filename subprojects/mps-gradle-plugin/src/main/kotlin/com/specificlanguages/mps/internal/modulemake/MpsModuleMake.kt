package com.specificlanguages.mps.internal.modulemake

import de.itemis.mps.gradle.launcher.MpsBackendLauncher
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.FileSystemOperations
import org.gradle.api.logging.Logging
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
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.jvm.toolchain.JavaLauncher
import org.gradle.process.JavaForkOptions
import org.gradle.process.ProcessForkOptions
import org.gradle.api.services.BuildService
import org.gradle.api.services.BuildServiceParameters
import org.gradle.workers.WorkAction
import org.gradle.workers.WorkParameters
import org.gradle.workers.WorkerExecutor
import java.io.File
import java.net.URLClassLoader
import javax.inject.Inject

/**
 * Makes (generates and compiles) one MPS module, or the modules of one module cycle, in a long-lived worker process
 * that runs MPS.
 *
 * File inputs are fingerprinted by their paths relative to their roots, so that outputs can be taken from the build
 * cache in a checkout at another location.
 */
@CacheableTask
internal abstract class MpsModuleMake : DefaultTask() {
    @get:Inject
    protected abstract val workerExecutor: WorkerExecutor

    @get:Inject
    protected abstract val fileSystemOperations: FileSystemOperations

    @get:Inject
    protected abstract val objects: ObjectFactory

    /** Descriptors of the modules to make. */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val targetDescriptors: ConfigurableFileCollection

    /** Model roots and Java libraries of the modules to make, without their output folders. */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val targetSources: ConfigurableFileCollection

    /**
     * Descriptors of the modules of this project the make needs loaded besides the targets: modules the targets
     * depend on, the languages they use, and their generators, runtimes and dependencies.
     */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val closureDescriptors: ConfigurableFileCollection

    /**
     * Model roots and Java libraries of [closureDescriptors]. MPS loads these modules from their models, and interprets
     * generator templates from them.
     */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val closureSources: ConfigurableFileCollection

    /**
     * Output folders of [closureDescriptors]: classes the make loads and compiles against, generation checkpoints and
     * class-loading dependencies (`deps.cp`).
     */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val closureOutputs: ConfigurableFileCollection

    /**
     * Folders the make writes, by name. Each is deleted before the make, and folders MPS doesn't write stay absent.
     */
    @get:OutputDirectories
    abstract val outputDirectories: MapProperty<String, File>

    @get:Input
    abstract val generatorOptions: Property<GeneratorOptions>

    /** Java language level to compile for, from the build's Java options. */
    @get:Input
    @get:Optional
    abstract val javaLevel: Property<String>

    @get:Internal("fingerprinted by mpsDistribution")
    abstract val mpsHome: DirectoryProperty

    /**
     * Fingerprint of the MPS distribution in [mpsHome]: the archive it was extracted from, or the jars and plugins of
     * the MPS home.
     */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val mpsDistribution: ConfigurableFileCollection

    /**
     * Folders and jars of packaged artifacts (external libraries, artifacts of builds of other projects). The worker
     * loads the IDEA plugins among them as plugins and the rest as libraries.
     */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val libraryRoots: ConfigurableFileCollection

    /** Path macros. Their values are absolute paths; the files they point to are covered by other inputs. */
    @get:Internal
    abstract val pathVariables: MapProperty<String, File>

    /** The worker code (without MPS) and project-loader. */
    @get:Classpath
    abstract val workerClasspath: ConfigurableFileCollection

    @get:Nested
    abstract val javaLauncher: Property<JavaLauncher>

    @get:Internal
    abstract val maxHeapSize: Property<String>

    /** Configuration and system folders of MPS in the worker. Shared by all makes of the project. */
    @get:Internal
    abstract val workerTemporaryDirectory: DirectoryProperty

    @TaskAction
    fun make() {
        // MPS compiles only classes that are older than their sources, so stale outputs could suppress compilation.
        fileSystemOperations.delete { delete(outputDirectories.get().values) }

        val libraryRootPaths = libraryRoots.files.filter { it.exists() }.map { it.absolutePath }.sorted()
        val macros = pathVariables.get().mapValues { it.value.absolutePath }.toSortedMap()
        val mpsHomeDirectory = mpsHome.get().asFile

        val queue = workerExecutor.processIsolation {
            forkOptions {
                maxHeapSize = this@MpsModuleMake.maxHeapSize.get()
                MpsBackendLauncher(objects).builder()
                    .withJavaLauncher(javaLauncher)
                    .withMpsHome(mpsHomeDirectory)
                    .withTemporaryDirectory(workerTemporaryDirectory.get().asFile)
                    .configure(IgnoringWorkingDirectory(this))
                // Makes with different packaged artifacts or macros need different workers, since MPS takes them
                // only when it starts.
                systemProperty("com.specificlanguages.mps.make.libraryRoots", libraryRootPaths.joinToString(File.pathSeparator))
                systemProperty("com.specificlanguages.mps.make.macros", macros.entries.joinToString(File.pathSeparator))
            }
        }

        queue.submit(MpsModuleMakeAction::class.java) {
            mpsHome.set(mpsHomeDirectory.absolutePath)
            workerClasspath.from(this@MpsModuleMake.workerClasspath)
            libraryRoots.set(libraryRootPaths)
            this.macros.set(macros)
            targets.set(targetDescriptors.files.map { it.absolutePath })
            closure.set(closureDescriptors.files.map { it.absolutePath })
            generatorOptions.set(this@MpsModuleMake.generatorOptions)
            javaLevel.set(this@MpsModuleMake.javaLevel)
            taskPath.set(path)
        }
    }
}

/**
 * Limits how many module makes run at a time. Module makes don't wait for their work to finish, so that Gradle can run
 * other tasks meanwhile; makes that use this service still run one at a time.
 */
internal abstract class ModuleMakeSlots : BuildService<BuildServiceParameters.None>

/**
 * Fork options for MPS without a working directory: workers don't support one, and MPS no longer writes into its
 * working directory.
 */
private class IgnoringWorkingDirectory(private val delegate: JavaForkOptions) : JavaForkOptions by delegate {
    override fun setWorkingDir(dir: File) {}
    override fun setWorkingDir(dir: Any) {}
    override fun workingDir(dir: Any): ProcessForkOptions = this
}

internal interface MpsModuleMakeParameters : WorkParameters {
    val mpsHome: Property<String>
    val workerClasspath: ConfigurableFileCollection
    val libraryRoots: ListProperty<String>
    val macros: MapProperty<String, String>
    val targets: ListProperty<String>
    val closure: ListProperty<String>
    val generatorOptions: Property<GeneratorOptions>
    val javaLevel: Property<String>
    val taskPath: Property<String>
}

/**
 * Runs one module make in the worker process. MPS and the worker code are loaded through class loaders created here
 * from the MPS home rather than through the Worker API classpath: MPS finds its home from the location of its jars, and
 * Gradle would serve classpath jars from copies in its cache.
 */
internal abstract class MpsModuleMakeAction : WorkAction<MpsModuleMakeParameters> {
    override fun execute() {
        val worker = workerClass(File(parameters.mpsHome.get()), parameters.workerClasspath.files.toList())
        val logger = Logging.getLogger(MpsModuleMakeAction::class.java)

        val previousLoader = Thread.currentThread().contextClassLoader
        val result = try {
            Thread.currentThread().contextClassLoader = worker.classLoader
            worker.getMethod("start", Map::class.java).invoke(
                null, mapOf(
                    "mpsHome" to parameters.mpsHome.get(),
                    "libraryRoots" to parameters.libraryRoots.get(),
                    "macros" to parameters.macros.get(),
                )
            )
            val options = parameters.generatorOptions.get()
            @Suppress("UNCHECKED_CAST")
            worker.getMethod("make", Map::class.java).invoke(
                null, mapOf(
                    "targets" to parameters.targets.get(),
                    "closure" to parameters.closure.get(),
                    "generatorOptions" to mapOf(
                        "strict" to options.strict,
                        "parallelThreads" to options.parallelThreads,
                        "inplace" to options.inplace,
                        "hideWarnings" to options.hideWarnings,
                        "createStaticRefs" to options.createStaticRefs,
                    ),
                    "javaLevel" to parameters.javaLevel.orNull,
                )
            ) as Map<String, Any?>
        } catch (e: java.lang.reflect.InvocationTargetException) {
            throw GradleException("Module make ${parameters.taskPath.get()} failed: ${e.targetException}", e.targetException)
        } finally {
            Thread.currentThread().contextClassLoader = previousLoader
        }

        @Suppress("UNCHECKED_CAST")
        val messages = result["messages"] as List<Array<String>>
        for ((kind, text) in messages) {
            when (kind) {
                "ERROR" -> logger.error(text)
                "WARNING" -> logger.warn(text)
                else -> logger.info(text)
            }
        }
        when (val outcome = result["outcome"]) {
            "SUCCESS" -> {}
            "NOTHING_TO_GENERATE" -> logger.info("Nothing to generate")
            else -> throw GradleException(
                "Module make ${parameters.taskPath.get()} failed ($outcome): " +
                        messages.filter { it[0] == "ERROR" }.joinToString("\n") { it[1] }.ifEmpty { "no error message" }
            )
        }
    }

    companion object {
        private val workerClasses = mutableMapOf<List<File>, Class<*>>()

        @Synchronized
        private fun workerClass(mpsHome: File, workerClasspath: List<File>): Class<*> =
            workerClasses.getOrPut(listOf(mpsHome) + workerClasspath) {
                val mpsJars = mpsHome.resolve("lib").walkTopDown()
                    .filter { it.isFile && it.name.endsWith(".jar") }
                    .sortedBy { it.path }
                    .map { it.toURI().toURL() }
                    .toList()
                val mpsLoader = URLClassLoader("mps", mpsJars.toTypedArray(), ClassLoader.getPlatformClassLoader())
                val workerLoader = URLClassLoader(
                    "mps-make-worker",
                    workerClasspath.map { it.toURI().toURL() }.toTypedArray(),
                    mpsLoader
                )
                Class.forName(WORKER_CLASS_NAME, true, workerLoader)
            }
    }
}

internal const val WORKER_CLASS_NAME = "com.specificlanguages.mps.internal.worker.MpsMakeWorker"
