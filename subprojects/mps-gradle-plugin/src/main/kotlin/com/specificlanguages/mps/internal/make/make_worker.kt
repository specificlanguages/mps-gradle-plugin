package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.internal.worker.protocol.MakeRequest
import com.specificlanguages.mps.internal.worker.protocol.MakeWorker
import com.specificlanguages.mps.internal.worker.protocol.WorkerIdentity
import com.specificlanguages.mps.productinfo.MpsProductInfo
import de.itemis.mps.gradle.launcher.MpsBackendLauncher
import java.io.File
import java.net.URI
import java.net.URLClassLoader
import java.util.Properties
import java.util.ServiceLoader
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.logging.Logging
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.Provider
import org.gradle.jvm.toolchain.JavaLauncher
import org.gradle.process.JavaForkOptions
import org.gradle.process.ProcessForkOptions
import org.gradle.workers.WorkAction
import org.gradle.workers.WorkParameters
import org.gradle.workers.WorkerExecutor

/** The [MakeWorker] implementation in the `worker` source set. */
private const val WORKER_CLASS_NAME = "com.specificlanguages.mps.internal.worker.MpsMakeWorker"

/** The project-loader dependency that the `mpsMakeWorker` configuration declares unless the build declares another. */
internal val DEFAULT_PROJECT_LOADER_DEPENDENCY: String by lazy {
    val properties = Properties()
    val resource = "/com/specificlanguages/mps/worker.properties"
    checkNotNull(MakeAction::class.java.getResourceAsStream(resource)) {
            "$resource is missing from the plugin classpath."
        }
        .use { properties.load(it) }
    properties.getProperty("projectLoader")
}

/** How the make worker is started. Make requests with the same spec share a worker process. */
internal class MakeWorkerSpec(
    val identity: WorkerIdentity,
    /** The worker code and project-loader. */
    val workerClasspath: Set<File>,
    val javaLauncher: Provider<JavaLauncher>,
    val maxHeapSize: String,
    /** Base directory holding per-worker MPS configuration, system, and log directories. */
    val workerDirectory: File,
)

/** Runs [request] in a make worker. Fails with MPS's errors if MPS fails to make the modules. */
internal fun make(workerExecutor: WorkerExecutor, objects: ObjectFactory, spec: MakeWorkerSpec, request: MakeRequest) {
    val mpsHome = File(spec.identity.mpsHome())
    val productInfo = MpsProductInfo.read(mpsHome.toPath())
    val queue = workerExecutor.processIsolation {
        forkOptions {
            maxHeapSize = spec.maxHeapSize
            MpsBackendLauncher(objects)
                .builder()
                .withJavaLauncher(spec.javaLauncher)
                .withMpsHome(mpsHome)
                .withTemporaryDirectory(spec.workerDirectory)
                .configure(IgnoringWorkingDirectory(this))
            jvmArgs(productInfo.bootClassPathJvmArguments())
            // Gradle reuses a worker process only for the same fork options.
            systemProperty(
                "com.specificlanguages.mps.make.artifactRoots",
                spec.identity.artifactRoots().joinToString(File.pathSeparator),
            )
            systemProperty(
                "com.specificlanguages.mps.make.pathVariables",
                spec.identity.pathVariables().toSortedMap().entries.joinToString(File.pathSeparator),
            )
        }
    }
    queue.submit(MakeAction::class.java) {
        workerClasspath.from(spec.workerClasspath)
        mpsClassPath.set(productInfo.classPath().map { it.toFile() })
        identity.set(spec.identity)
        workerDirectory.set(spec.workerDirectory)
        this.request.set(request)
    }
    // Do not call queue.await(): DefaultWorkQueue.await() holds the project lock across tasks and would block
    // intra-project parallelism. Gradle's TaskExecution awaits submitted work with RELEASE_PROJECT_LOCKS while keeping
    // the MakeWorkerSlot lease until the work item finishes and before snapshotting outputs.
}

/** Fork options without a working directory, which workers don't support. */
private class IgnoringWorkingDirectory(private val delegate: JavaForkOptions) : JavaForkOptions by delegate {
    override fun setWorkingDir(dir: File) {
        // Ignored.
    }

    override fun setWorkingDir(dir: Any) {
        // Ignored.
    }

    override fun workingDir(dir: Any): ProcessForkOptions = this
}

internal interface MakeParameters : WorkParameters {
    val workerClasspath: ConfigurableFileCollection
    /** The class path of MPS, in order. */
    val mpsClassPath: ListProperty<File>
    val identity: Property<WorkerIdentity>
    val workerDirectory: Property<File>
    val request: Property<MakeRequest>
}

/** Runs one make request in the worker process. */
internal abstract class MakeAction : WorkAction<MakeParameters> {
    override fun execute() {
        val worker =
            WorkerClassLoaders.worker(
                parameters.mpsClassPath.get(),
                parameters.workerClasspath.files.toList(),
                parameters.workerDirectory.get(),
            )
        fun logHint() = "MPS's other messages are in ${worker.logFile()}."

        // MakeWorker.make declares `throws Exception`.
        @Suppress("TooGenericExceptionCaught")
        val result =
            try {
                worker.make(parameters.identity.get(), parameters.request.get())
            } catch (e: Exception) {
                throw GradleException("MPS failed to make the modules: $e\n${logHint()}", e)
            }
        if (!result.successful()) {
            throw GradleException(
                "MPS failed to make the modules:\n" + result.errors().joinToString("\n") + "\n" + logHint()
            )
        }
        Logging.getLogger(MakeAction::class.java).info(logHint())
    }
}

/**
 * Creates the worker in a worker process: MPS is loaded from its class path in the MPS home, as `product-info.json`
 * lists it, and the worker code and project-loader in a child class loader. MPS is not loaded through the Worker API
 * classpath because MPS finds its home from the location of its jars, and Gradle would serve classpath jars from copies
 * in its cache. The worker's class loader takes the protocol types from the plugin's class loader, so that the plugin
 * and the worker exchange instances of the same classes.
 *
 * The worker is the [MakeWorker] service that the worker code and project-loader provide, or else the class
 * [WORKER_CLASS_NAME]. The worker code doesn't provide the service, so a service on the `mpsMakeWorker` configuration
 * replaces it.
 *
 * Workers are kept for the life of the worker process, so that MPS started by a worker stays available to later make
 * requests.
 */
private object WorkerClassLoaders {
    private val workers = mutableMapOf<Pair<List<File>, List<File>>, MakeWorker>()
    private var slotDirectory: WorkerSlotDirectory? = null

    @Synchronized
    fun worker(mpsClassPath: List<File>, workerClasspath: List<File>, workerDirectory: File): MakeWorker {
        // Isolate IDEA config/system/log per worker JVM before MPS's PathManager loads and caches those properties.
        val existingSlot = slotDirectory
        if (existingSlot == null) {
            val acquired = WorkerSlotDirectory.acquire(workerDirectory)
            System.setProperty("idea.config.path", acquired.configDirectory.absolutePath)
            System.setProperty("idea.system.path", acquired.systemDirectory.absolutePath)
            slotDirectory = acquired
        } else {
            check(existingSlot.isIn(workerDirectory)) {
                "Worker process already initialized in ${existingSlot.baseDirectory}, " +
                    "cannot switch to $workerDirectory."
            }
        }
        return workers.getOrPut(mpsClassPath to workerClasspath) {
            val mpsJars = mpsClassPath.map { it.toURI().toURL() }
            val mpsLoader = URLClassLoader("mps", mpsJars.toTypedArray(), ClassLoader.getPlatformClassLoader())
            val parent = ProtocolSharingClassLoader(MakeWorker::class.java.classLoader, mpsLoader)
            val workerJars = workerClasspath.map { it.toURI().toURL() }
            val workerLoader = URLClassLoader("mps-make-worker", workerJars.toTypedArray(), parent)
            ServiceLoader.load(MakeWorker::class.java, workerLoader).findFirst().orElseGet {
                Class.forName(WORKER_CLASS_NAME, true, workerLoader).getConstructor().newInstance() as MakeWorker
            }
        }
    }
}

/** Loads the classes of the protocol package from [protocolLoader] and all others from [parent]. */
private class ProtocolSharingClassLoader(private val protocolLoader: ClassLoader, parent: ClassLoader) :
    ClassLoader("mps-make-protocol", parent) {
    private val protocolPackage = MakeWorker::class.java.packageName + "."

    override fun loadClass(name: String, resolve: Boolean): Class<*> =
        if (name.startsWith(protocolPackage)) protocolLoader.loadClass(name) else super.loadClass(name, resolve)
}

/**
 * The folder or jar that holds the worker code: the classes of the plugin's `worker` source set, packaged into the
 * plugin jar.
 */
internal fun workerCodeLocation(): File {
    val resource = WORKER_CLASS_NAME.replace('.', '/') + ".class"
    val url =
        checkNotNull(MakeAction::class.java.classLoader.getResource(resource)) {
            "The MPS make worker ($resource) is missing from the plugin classpath."
        }
    return when (url.protocol) {
        "jar" -> File(URI(url.path.substringBefore("!/")))
        "file" -> File(url.toURI()).path.removeSuffix(File(resource).path).let(::File)
        else -> error("Cannot locate the MPS make worker from $url.")
    }
}
