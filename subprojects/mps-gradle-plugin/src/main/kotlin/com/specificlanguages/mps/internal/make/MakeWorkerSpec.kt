package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.internal.worker.protocol.WorkerIdentity
import java.io.File
import org.gradle.api.provider.Provider
import org.gradle.jvm.toolchain.JavaLauncher

/** How the make worker is started. Make requests with the same spec share a worker process. */
internal class MakeWorkerSpec(
    val identity: WorkerIdentity,
    /** Additional environment variables merged on top of the current process environment. */
    val environment: Map<String, String>,
    /** The worker code and project-loader. */
    val workerClasspath: Set<File>,
    val javaLauncher: Provider<JavaLauncher>,
    val maxHeapSize: String,
    /** Base directory holding per-worker MPS configuration, system, and log directories. */
    val workerDirectory: File,
)
