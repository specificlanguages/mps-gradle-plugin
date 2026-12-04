package com.specificlanguages.mps.internal.modulemake

import com.specificlanguages.mps.modelparser.ModuleDescriptor
import com.specificlanguages.mps.internal.worker.protocol.GeneratorOptions
import com.specificlanguages.mps.internal.worker.protocol.MakeRequest
import com.specificlanguages.mps.internal.worker.protocol.MakeResult.Message
import com.specificlanguages.mps.internal.worker.protocol.MakeResult.Outcome
import com.specificlanguages.mps.internal.worker.protocol.WorkerIdentity
import de.itemis.mps.gradle.launcher.MpsBackendLauncher
import org.gradle.api.DefaultTask
import com.specificlanguages.mps.productinfo.MpsProductInfo
import com.specificlanguages.mps.productinfo.MpsProductInfoException
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.FileSystemOperations
import org.gradle.api.logging.Logging
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.MapProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.Provider
import org.gradle.api.services.BuildService
import org.gradle.api.services.BuildServiceParameters
import org.gradle.api.services.BuildServiceSpec
import org.gradle.api.tasks.Classpath
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.Nested
import org.gradle.api.tasks.TaskAction
import org.gradle.jvm.toolchain.JavaLauncher
import org.gradle.process.JavaForkOptions
import org.gradle.process.ProcessForkOptions
import org.gradle.work.DisableCachingByDefault
import org.gradle.workers.WorkAction
import org.gradle.workers.WorkParameters
import org.gradle.workers.WorkerExecutor
import java.io.File
import java.nio.file.Path
import javax.inject.Inject

private const val INPUTS_INCOMPLETE = "not all inputs are declared yet, the task never is up to date"

/** A make (generation and compilation) of MPS modules in a long-lived worker process that runs MPS. */
@DisableCachingByDefault(because = "The inputs of a module make are not declared completely yet")
internal abstract class MpsMake : DefaultTask() {
    @get:Inject
    protected abstract val workerExecutor: WorkerExecutor

    @get:Inject
    protected abstract val fileSystemOperations: FileSystemOperations

    @get:Inject
    protected abstract val objects: ObjectFactory

    @get:Input
    abstract val generatorOptions: Property<GeneratorOptions>

    @get:Internal(INPUTS_INCOMPLETE)
    abstract val mpsHome: DirectoryProperty

    /**
     * Artifacts roots: extracted external libraries and artifacts directories of MPS builds of other Gradle projects.
     * The worker loads the IDEA plugins in them.
     */
    @get:Internal(INPUTS_INCOMPLETE)
    abstract val pluginRoots: ConfigurableFileCollection

    @get:Internal(INPUTS_INCOMPLETE)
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

    init {
        outputs.upToDateWhen { false }
    }

    /**
     * Makes the modules with descriptors [targets], with the modules with descriptors [closure] loaded, after deleting
     * [outputs].
     */
    protected fun make(targets: Collection<Path>, closure: Collection<Path>, outputs: Collection<Path>) {
        // MPS compiles only classes that are older than their sources, so stale outputs could suppress compilation.
        fileSystemOperations.delete { delete(outputs) }

        val identity = WorkerIdentity(
            /* mpsHome = */ mpsHome.get().asFile.absolutePath,
            /* pluginRoots = */ pluginRoots.files.filter { it.exists() }.map { it.absolutePath }.sorted(),
            /* pathVariables = */ pathVariables.get().mapValues { it.value.absolutePath },
        )
        val productInfo = try {
            MpsProductInfo.read(mpsHome.get().asFile.toPath())
        } catch (e: MpsProductInfoException) {
            throw GradleException("Cannot find out how to start MPS from ${identity.mpsHome()}: ${e.message}", e)
        }
        val queue = workerExecutor.processIsolation {
            forkOptions {
                maxHeapSize = this@MpsMake.maxHeapSize.get()
                MpsBackendLauncher(objects).builder()
                    .withJavaLauncher(javaLauncher)
                    .withMpsHome(File(identity.mpsHome()))
                    .withTemporaryDirectory(workerTemporaryDirectory.get().asFile)
                    .configure(IgnoringWorkingDirectory(this))
                jvmArgs(productInfo.bootClassPathJvmArguments())
                separateWorkerPerIdentity(identity)
            }
        }

        queue.submit(MpsModuleMakeAction::class.java) {
            workerClasspath.from(this@MpsMake.workerClasspath)
            mpsClassPath.set(productInfo.classPath().map { it.toFile() })
            this.identity.set(identity)
            request.set(
                MakeRequest(
                    /* targets = */ targets.map { it.toAbsolutePath().toString() },
                    /* closure = */ closure.map { it.toAbsolutePath().toString() },
                    /* generatorOptions = */ generatorOptions.get(),
                    /* javaLevel = */ null,
                )
            )
            taskPath.set(path)
        }
        queue.await()
    }
}

/**
 * Makes the build solutions of [builds], which generates their Ant build scripts, and the modules of the MPS project
 * they need. The make is planned when the task runs.
 */
@DisableCachingByDefault(because = "The inputs of a module make are not declared completely yet")
internal abstract class MakeBuildSolutions : MpsMake() {
    @get:Internal(INPUTS_INCOMPLETE)
    abstract val builds: ListProperty<PlannedBuild>

    @TaskAction
    fun make() {
        val pathVariables = pathVariables.get().mapValues { it.value.toPath() }
        val plan = planBuildScriptMake(builds.get(), pathVariables, FileSystemMpsFiles())
        if (plan.targets.isEmpty()) {
            didWork = false
            return
        }
        make(
            targets = plan.targets.map { it.file },
            closure = plan.closure.map { it.file }.distinct(),
            outputs = plan.outputs,
        )
    }
}

/**
 * Makes the fork options of workers for different identities differ, so that Gradle doesn't reuse a worker process
 * started for another identity: MPS takes the identity only when it starts.
 */
private fun JavaForkOptions.separateWorkerPerIdentity(identity: WorkerIdentity) {
    systemProperty(
        "com.specificlanguages.mps.make.pluginRoots",
        identity.pluginRoots().joinToString(File.pathSeparator),
    )
    systemProperty(
        "com.specificlanguages.mps.make.pathVariables",
        identity.pathVariables().toSortedMap().entries.joinToString(File.pathSeparator),
    )
}

/**
 * Limits module makes to one at a time across the build ([maxParallelUsages][BuildServiceSpec.getMaxParallelUsages]
 * 1).
 */
internal abstract class ModuleMakeWorkerSlot : BuildService<BuildServiceParameters.None>

/**
 * Registers the build service that keeps module makes to one at a time, and so to one worker process, across the
 * build. Tasks declare their use of it with [usesService][org.gradle.api.Task.usesService] only: a project whose
 * plugin classes come from another class loader than those of the project that registered the service gets a provider
 * of a service whose class differs from its own [ModuleMakeWorkerSlot].
 */
internal fun registerWorkerSlot(project: Project): Provider<out BuildService<*>> =
    project.gradle.sharedServices.registerIfAbsent("mpsModuleMakeWorkerSlot", ModuleMakeWorkerSlot::class.java) {
        maxParallelUsages.set(1)
    }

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
    val workerClasspath: ConfigurableFileCollection
    /** The class path of MPS, in order. */
    val mpsClassPath: ListProperty<File>
    val identity: Property<WorkerIdentity>
    val request: Property<MakeRequest>
    val taskPath: Property<String>
}

/** Runs one module make in the worker process. */
internal abstract class MpsModuleMakeAction : WorkAction<MpsModuleMakeParameters> {
    override fun execute() {
        val identity = parameters.identity.get()
        val worker = WorkerClassLoaders.worker(parameters.mpsClassPath.get(), parameters.workerClasspath.files.toList())
        val logger = Logging.getLogger(MpsModuleMakeAction::class.java)

        val previousLoader = Thread.currentThread().contextClassLoader
        val result = try {
            Thread.currentThread().contextClassLoader = worker.javaClass.classLoader
            worker.start(identity)
            worker.make(parameters.request.get())
        } catch (e: Exception) {
            throw GradleException("Module make ${parameters.taskPath.get()} failed: $e", e)
        } finally {
            Thread.currentThread().contextClassLoader = previousLoader
        }

        for (message in result.messages()) {
            when (message.kind()!!) {
                Message.Kind.ERROR -> logger.error(message.text())
                Message.Kind.WARNING -> logger.warn(message.text())
                Message.Kind.INFO -> logger.info(message.text())
            }
        }
        when (result.outcome()!!) {
            Outcome.SUCCESS -> {}
            Outcome.NOTHING_TO_GENERATE -> logger.info("Nothing to generate")
            Outcome.FAILED -> throw GradleException(
                "Module make ${parameters.taskPath.get()} failed: " +
                        result.messages().filter { it.kind() == Message.Kind.ERROR }.joinToString("\n") { it.text() }
                            .ifEmpty { "no error message" }
            )
        }
    }
}
