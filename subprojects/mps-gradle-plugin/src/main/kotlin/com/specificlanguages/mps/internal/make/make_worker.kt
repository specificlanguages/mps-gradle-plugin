package com.specificlanguages.mps.internal.make

import com.eclipsesource.json.Json
import com.specificlanguages.mps.deps.extractor.MpsModuleDepsExtractor
import com.specificlanguages.mps.internal.worker.protocol.ExtractModuleDepsRequest
import com.specificlanguages.mps.internal.worker.protocol.MakeRequest
import com.specificlanguages.mps.internal.worker.protocol.MakeWorker
import com.specificlanguages.mps.internal.worker.protocol.ModuleDepsWorker
import com.specificlanguages.mps.internal.worker.protocol.WorkerIdentity
import com.specificlanguages.mps.productinfo.MpsProductInfo
import de.itemis.mps.gradle.launcher.MpsBackendLauncher
import java.io.File
import java.net.URI
import java.net.URLClassLoader
import java.nio.ByteBuffer
import java.nio.file.Files
import java.security.MessageDigest
import java.util.HexFormat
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

/** The [ModuleDepsWorker] implementation in the `worker` source set. */
private const val MODULE_DEPS_WORKER_CLASS_NAME = "com.specificlanguages.mps.internal.worker.MpsModuleDepsWorker"

private val WORKER_PROPERTIES: Properties by lazy {
    val properties = Properties()
    val resource = "/com/specificlanguages/mps/worker.properties"
    checkNotNull(MakeAction::class.java.getResourceAsStream(resource)) {
            "$resource is missing from the plugin classpath."
        }
        .use { properties.load(it) }
    properties
}

/**
 * The project-loader dependency that the `mpsMakeWorker` configuration declares unless the Gradle build declares
 * another.
 */
internal val DEFAULT_PROJECT_LOADER_DEPENDENCY: String by lazy { WORKER_PROPERTIES.getProperty("projectLoader") }

/**
 * The execute-generators dependency that the `executeGenerators` configuration declares unless the Gradle build
 * declares another.
 */
internal val DEFAULT_EXECUTE_GENERATORS_DEPENDENCY: String by lazy {
    WORKER_PROPERTIES.getProperty("executeGenerators")
}

/** Builds a [MakeWorkerSpec] from the common worker-task settings. */
internal fun makeWorkerSpec(
    mpsHome: File,
    artifactRoots: Set<File>,
    pathVariables: Map<String, File>,
    environment: Map<String, String>,
    workerClasspath: Set<File>,
    javaLauncher: Provider<JavaLauncher>,
    maxHeapSize: String,
    workerDirectory: File,
): MakeWorkerSpec =
    MakeWorkerSpec(
        identity =
            WorkerIdentity(
                /* mpsHome = */ mpsHome.absolutePath,
                /* artifactRoots = */ artifactRoots.map { it.absolutePath }.sorted(),
                /* pathVariables = */ pathVariables.mapValues { it.value.absolutePath },
            ),
        environment = environment,
        workerClasspath = workerClasspath,
        javaLauncher = javaLauncher,
        maxHeapSize = maxHeapSize,
        workerDirectory = workerDirectory,
    )

/**
 * Runs [request] in a make worker and ensures [outputDirectories] exist once MPS succeeds. Fails with MPS's errors if
 * MPS fails to make the modules.
 */
internal fun make(
    workerExecutor: WorkerExecutor,
    objects: ObjectFactory,
    spec: MakeWorkerSpec,
    request: MakeRequest,
    outputDirectories: Collection<File>,
) {
    submitWorkerAction(workerExecutor, objects, spec, MakeAction::class.java) {
        this.request.set(request)
        this.outputDirectories.set(outputDirectories.toList())
    }
    // Do not call queue.await(): DefaultWorkQueue.await() holds the project lock across tasks and would block
    // intra-project parallelism. Gradle's TaskExecution awaits submitted work with RELEASE_PROJECT_LOCKS while keeping
    // the MpsTaskSlot lease until the work item finishes and before snapshotting outputs.
}

/** Runs [request] in a worker process to extract or verify `<descriptor>.deps.json` files. */
internal fun extractModuleDeps(
    workerExecutor: WorkerExecutor,
    objects: ObjectFactory,
    spec: MakeWorkerSpec,
    request: ExtractModuleDepsRequest,
) {
    submitWorkerAction(workerExecutor, objects, spec, ExtractModuleDepsAction::class.java) {
        this.request.set(request)
    }
}

private fun <P : MpsWorkerParameters> submitWorkerAction(
    workerExecutor: WorkerExecutor,
    objects: ObjectFactory,
    spec: MakeWorkerSpec,
    actionClass: Class<out WorkAction<P>>,
    configure: P.() -> Unit,
) {
    val mpsHome = File(spec.identity.mpsHome())
    val productInfo = MpsProductInfo.read(mpsHome.toPath())
    val queue = workerExecutor.processIsolation {
        forkOptions {
            maxHeapSize = spec.maxHeapSize
            // DefaultProcessWorkerSpec sanitizes forkOptions.environment down to locale variables, so always merge the
            // inherited host environment with spec.environment at execution time (keeping configuration cache clean).
            environment(System.getenv() + spec.environment)
            MpsBackendLauncher(objects)
                .builder()
                .withJavaLauncher(spec.javaLauncher)
                .withMpsHome(mpsHome)
                .withTemporaryDirectory(spec.workerDirectory)
                .configure(IgnoringWorkingDirectory(this))
            jvmArgs(productInfo.bootClassPathJvmArguments())
            // Gradle reuses a worker process when existing forkOptions are a superset of requested ones, so pin
            // fixed-key properties (hashing environment values to avoid exposing secrets on the command line).
            systemProperty(
                "com.specificlanguages.mps.make.artifactRoots",
                spec.identity.artifactRoots().joinToString(File.pathSeparator),
            )
            systemProperty(
                "com.specificlanguages.mps.make.pathVariables",
                spec.identity.pathVariables().toSortedMap().entries.joinToString(File.pathSeparator),
            )
            systemProperty("com.specificlanguages.mps.make.environmentHash", environmentHash(spec.environment))
        }
    }
    queue.submit(actionClass) {
        workerClasspath.from(spec.workerClasspath)
        mpsClassPath.set(productInfo.classPath().map { it.toFile() })
        identity.set(spec.identity)
        workerDirectory.set(spec.workerDirectory)
        configure()
    }
}

/** Length-delimited SHA-256 digest of [environment] entries so worker reuse matches exact overlay maps. */
private fun environmentHash(environment: Map<String, String>): String {
    val digest = MessageDigest.getInstance("SHA-256")
    val lengthBuffer = ByteBuffer.allocate(Int.SIZE_BYTES)
    fun updatePart(text: String) {
        val bytes = text.toByteArray(Charsets.UTF_8)
        lengthBuffer.clear()
        lengthBuffer.putInt(bytes.size)
        digest.update(lengthBuffer.array())
        digest.update(bytes)
    }
    for ((key, value) in environment.toSortedMap()) {
        updatePart(key)
        updatePart(value)
    }
    return HexFormat.of().formatHex(digest.digest())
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

/** Shared Gradle Worker API parameters for running MPS in a worker process. */
private interface MpsWorkerParameters : WorkParameters {
    val workerClasspath: ConfigurableFileCollection
    /** The class path of MPS, in order. */
    val mpsClassPath: ListProperty<File>
    val identity: Property<WorkerIdentity>
    val workerDirectory: Property<File>
}

/** Worker parameters for [MakeAction], carrying a make request and its declared output directories. */
private interface MakeParameters : MpsWorkerParameters {
    val request: Property<MakeRequest>
    val outputDirectories: ListProperty<File>
}

/** Worker parameters for [ExtractModuleDepsAction], carrying a module deps extraction or verification request. */
private interface ExtractModuleDepsParameters : MpsWorkerParameters {
    val request: Property<ExtractModuleDepsRequest>
}

/** Runs one make request in the worker process. */
private abstract class MakeAction : WorkAction<MakeParameters> {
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
        // Ensure declared output directories exist even when MPS generated 0 files into them: Ant build scripts
        // unconditionally `<mkdir>` directories like `source_gen` and `test_gen`, which would otherwise invalidate
        // Gradle's output snapshot on every subsequent incremental Gradle build.
        for (directory in parameters.outputDirectories.get()) {
            Files.createDirectories(directory.toPath())
        }
        Logging.getLogger(MakeAction::class.java).info(logHint())
    }
}

/** Runs one module deps extraction or verification request in a worker process. */
private abstract class ExtractModuleDepsAction : WorkAction<ExtractModuleDepsParameters> {
    override fun execute() {
        WorkerClassLoaders.withModuleDepsWorker(
            parameters.mpsClassPath.get(),
            parameters.workerClasspath.files.toList(),
            parameters.workerDirectory.get(),
        ) { worker ->
            fun logHint() = "MPS's other messages are in ${worker.logFile()}."

            @Suppress("TooGenericExceptionCaught")
            val result =
                try {
                    worker.extract(parameters.identity.get(), parameters.request.get())
                } catch (e: Exception) {
                    throw GradleException("MPS failed to extract module deps: $e\n${logHint()}", e)
                }
            if (result.differences().isNotEmpty()) {
                throw GradleException(
                    "Module deps files are out of date:\n" +
                        result.differences().joinToString("\n") +
                        "\nRun './gradlew updateModuleDeps' to update them."
                )
            }
            val logger = Logging.getLogger(ExtractModuleDepsAction::class.java)
            if (result.writtenFiles().isNotEmpty()) {
                logger.lifecycle("Updated {} module deps file(s).", result.writtenFiles().size)
            }
            logger.info(logHint())
        }
    }
}

/**
 * Creates workers in a worker process: MPS is loaded from its class path in the MPS home, as `product-info.json` lists
 * it, and the worker code and project-loader in a child class loader.
 */
private object WorkerClassLoaders {
    private val workers = mutableMapOf<Pair<List<File>, List<File>>, MakeWorker>()
    private var slotDirectory: WorkerSlotDirectory? = null

    @Synchronized
    fun worker(mpsClassPath: List<File>, workerClasspath: List<File>, workerDirectory: File): MakeWorker {
        ensureSlotDirectory(workerDirectory)
        return workers.getOrPut(mpsClassPath to workerClasspath) {
            val (_, workerLoader) = createClassLoaders(mpsClassPath, workerClasspath)
            loadService(MakeWorker::class.java, WORKER_CLASS_NAME, workerLoader)
        }
    }

    /**
     * Runs [action] with a fresh [ModuleDepsWorker] in a disposable class loader so each extraction gets a clean
     * `MpsEnvironment` even when `updateModuleDeps` and `checkModuleDeps` run in the same Gradle invocation.
     */
    @Synchronized
    fun withModuleDepsWorker(
        mpsClassPath: List<File>,
        workerClasspath: List<File>,
        workerDirectory: File,
        action: (ModuleDepsWorker) -> Unit,
    ) {
        ensureSlotDirectory(workerDirectory)
        val (mpsLoader, workerLoader) = createClassLoaders(mpsClassPath, workerClasspath)
        try {
            action(loadService(ModuleDepsWorker::class.java, MODULE_DEPS_WORKER_CLASS_NAME, workerLoader))
        } finally {
            workerLoader.close()
            mpsLoader.close()
        }
    }

    private fun ensureSlotDirectory(workerDirectory: File) {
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
    }

    private fun createClassLoaders(
        mpsClassPath: List<File>,
        workerClasspath: List<File>,
    ): Pair<URLClassLoader, URLClassLoader> {
        val mpsJars = mpsClassPath.map { it.toURI().toURL() }
        val mpsLoader = URLClassLoader("mps", mpsJars.toTypedArray(), ClassLoader.getPlatformClassLoader())
        val parent = ProtocolSharingClassLoader(MakeWorker::class.java.classLoader, mpsLoader)
        val workerJars = workerClasspath.map { it.toURI().toURL() }
        val workerLoader = URLClassLoader("mps-make-worker", workerJars.toTypedArray(), parent)
        return mpsLoader to workerLoader
    }

    private fun <T> loadService(type: Class<T>, defaultClassName: String, loader: ClassLoader): T =
        ServiceLoader.load(type, loader).findFirst().orElseGet {
            type.cast(Class.forName(defaultClassName, true, loader).getConstructor().newInstance())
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
internal fun workerCodeLocation(): File = resourceLocation(WORKER_CLASS_NAME.replace('.', '/') + ".class")

/**
 * The folders or jars that hold the worker code, `mps-project-model` extractor, and `minimal-json` (deduplicated into
 * the plugin jar + `minimal-json` jar when running from the published shadowed plugin).
 */
internal fun moduleDepsWorkerCodeLocations(): List<File> =
    listOf(
            workerCodeLocation(),
            classLocation(MpsModuleDepsExtractor::class.java),
            classLocation(Json::class.java),
        )
        .distinct()

private fun classLocation(type: Class<*>): File = resourceLocation(type.name.replace('.', '/') + ".class")

private fun resourceLocation(resource: String): File {
    val url =
        checkNotNull(MakeAction::class.java.classLoader.getResource(resource)) {
            "Resource ($resource) is missing from the plugin classpath."
        }
    return when (url.protocol) {
        "jar" -> File(URI(url.path.substringBefore("!/")))
        "file" -> File(url.toURI()).path.removeSuffix(File(resource).path).let(::File)
        else -> error("Cannot locate $resource from $url.")
    }
}
