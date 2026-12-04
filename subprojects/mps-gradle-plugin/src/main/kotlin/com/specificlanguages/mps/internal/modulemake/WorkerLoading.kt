package com.specificlanguages.mps.internal.modulemake

import com.specificlanguages.mps.internal.worker.protocol.MakeWorker
import org.gradle.api.GradleException
import java.io.File
import java.net.URI
import java.net.URLClassLoader
import java.util.Properties

/** The [MakeWorker] implementation in the `worker` source set. */
internal const val WORKER_CLASS_NAME = "com.specificlanguages.mps.internal.worker.MpsMakeWorker"

/** The project-loader dependency that the `mpsMakeWorker` configuration declares unless the build declares another. */
internal val DEFAULT_PROJECT_LOADER_DEPENDENCY: String by lazy {
    val properties = Properties()
    val resource = "/com/specificlanguages/mps/worker.properties"
    (WorkerClassLoaders::class.java.getResourceAsStream(resource)
        ?: throw GradleException("$resource is missing from the plugin classpath.")).use { properties.load(it) }
    properties.getProperty("projectLoader")
}

/**
 * The folder or jar that holds the worker code: the classes of the plugin's `worker` source set, packaged into the
 * plugin jar.
 */
internal fun workerCodeLocation(): File {
    val resource = WORKER_CLASS_NAME.replace('.', '/') + ".class"
    val url = WorkerClassLoaders::class.java.classLoader.getResource(resource)
        ?: throw GradleException("The MPS module make worker ($resource) is missing from the plugin classpath.")
    return when (url.protocol) {
        "jar" -> File(URI(url.path.substringBefore("!/")))
        "file" -> File(url.toURI()).path.removeSuffix(File(resource).path).let(::File)
        else -> throw GradleException("Cannot locate the MPS module make worker from $url.")
    }
}

/**
 * Creates the worker in a worker process: MPS is loaded from the jars of the MPS home, and the worker code and
 * project-loader in a child class loader. MPS is not loaded through the Worker API classpath because MPS finds its home
 * from the location of its jars, and Gradle would serve classpath jars from copies in its cache. The worker's class
 * loader takes the protocol types from the plugin's class loader, so that the plugin and the worker exchange instances
 * of the same classes.
 *
 * Workers are kept for the life of the worker process, so that MPS started by a worker stays available to later makes.
 */
internal object WorkerClassLoaders {
    private val workers = mutableMapOf<List<File>, MakeWorker>()

    @Synchronized
    fun worker(mpsHome: File, workerClasspath: List<File>): MakeWorker =
        workers.getOrPut(listOf(mpsHome) + workerClasspath) {
            val mpsJars = mpsHome.resolve("lib").walkTopDown()
                .filter { it.isFile && it.name.endsWith(".jar") }
                .sortedBy { it.path }
                .map { it.toURI().toURL() }
                .toList()
            val mpsLoader = URLClassLoader("mps", mpsJars.toTypedArray(), ClassLoader.getPlatformClassLoader())
            val parent = ProtocolSharingClassLoader(MakeWorker::class.java.classLoader, mpsLoader)
            val workerLoader = URLClassLoader("mps-make-worker", workerClasspath.map { it.toURI().toURL() }.toTypedArray(), parent)
            Class.forName(WORKER_CLASS_NAME, true, workerLoader).getConstructor().newInstance() as MakeWorker
        }
}

/** Loads the classes of the protocol package from [protocolLoader] and all others from [parent]. */
private class ProtocolSharingClassLoader(private val protocolLoader: ClassLoader, parent: ClassLoader) :
    ClassLoader("mps-make-protocol", parent) {
    private val protocolPackage = MakeWorker::class.java.packageName + "."

    override fun loadClass(name: String, resolve: Boolean): Class<*> =
        if (name.startsWith(protocolPackage)) protocolLoader.loadClass(name) else super.loadClass(name, resolve)
}
