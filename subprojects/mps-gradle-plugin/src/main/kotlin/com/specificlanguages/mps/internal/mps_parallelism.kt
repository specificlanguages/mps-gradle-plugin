package com.specificlanguages.mps.internal

import com.sun.management.OperatingSystemMXBean
import java.lang.management.ManagementFactory
import java.util.Locale
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.Task
import org.gradle.api.provider.Provider
import org.gradle.api.services.BuildService
import org.gradle.api.services.BuildServiceParameters

internal const val MAX_PARALLEL_MAKE_TASKS_PROPERTY = "com.specificlanguages.mps.maxParallelMakeTasks"

private const val BYTES_PER_GIB = 1024L * 1024L * 1024L
private const val RESERVED_MEMORY_BYTES = 8L * BYTES_PER_GIB
// Default worker heap (2 GiB) plus 1 GiB JVM and native overhead per concurrent worker.
private const val MEMORY_PER_WORKER_BYTES = 3L * BYTES_PER_GIB
private const val CPUS_PER_WORKER = 4
private const val MIN_PARALLEL_MAKE_TASKS = 1

internal data class ResolvedMaxParallelMakeTasks(val value: Int, val reason: String)

internal fun defaultMaxParallelMakeTasks(cpus: Int, physicalMemoryBytes: Long?): Int {
    if (physicalMemoryBytes == null || physicalMemoryBytes <= 0L) return MIN_PARALLEL_MAKE_TASKS
    val byCpu = cpus / CPUS_PER_WORKER
    val availableMemory = (physicalMemoryBytes - RESERVED_MEMORY_BYTES).coerceAtLeast(0L)
    val byMemory = (availableMemory / MEMORY_PER_WORKER_BYTES).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    return maxOf(MIN_PARALLEL_MAKE_TASKS, minOf(byCpu, byMemory))
}

internal fun parseMaxParallelMakeTasks(raw: String): Int =
    raw.trim().toIntOrNull()?.takeIf { it >= MIN_PARALLEL_MAKE_TASKS }
        ?: throw GradleException(
            "Gradle property '$MAX_PARALLEL_MAKE_TASKS_PROPERTY' must be a positive integer, was '$raw'."
        )

internal fun hostPhysicalMemoryBytes(): Long? =
    (ManagementFactory.getOperatingSystemMXBean() as? OperatingSystemMXBean)?.totalMemorySize?.takeIf { it > 0L }

internal fun resolveMaxParallelMakeTasks(project: Project): ResolvedMaxParallelMakeTasks {
    val override = project.providers.gradleProperty(MAX_PARALLEL_MAKE_TASKS_PROPERTY).orNull
    if (override != null) {
        val value = parseMaxParallelMakeTasks(override)
        return ResolvedMaxParallelMakeTasks(
            value,
            "Gradle property $MAX_PARALLEL_MAKE_TASKS_PROPERTY=${override.trim()}",
        )
    }
    val cpus = Runtime.getRuntime().availableProcessors()
    val memoryBytes = hostPhysicalMemoryBytes()
    val value = defaultMaxParallelMakeTasks(cpus, memoryBytes)
    val memoryDescription =
        if (memoryBytes == null) "unknown"
        else String.format(Locale.ROOT, "%.1f GiB", memoryBytes.toDouble() / BYTES_PER_GIB)
    return ResolvedMaxParallelMakeTasks(value, "default for $cpus CPUs and $memoryDescription memory")
}

/** Caps concurrent make tasks across the Gradle build to the resolved worker parallelism limit. */
internal abstract class MakeWorkerSlot : BuildService<BuildServiceParameters.None>

/**
 * Registers the build service that caps concurrent make tasks across the Gradle build. Tasks declare their use of it
 * with [usesService][Task.usesService] only: a project whose plugin classes come from another class loader than those
 * of the project that registered the service gets a provider of a service whose class differs from its own
 * [MakeWorkerSlot].
 */
internal fun registerMakeWorkerSlot(project: Project): Provider<out BuildService<*>> {
    val resolved = resolveMaxParallelMakeTasks(project)
    return project.gradle.sharedServices.registerIfAbsent("mpsMakeWorkerSlot", MakeWorkerSlot::class.java) {
        maxParallelUsages.set(resolved.value)
        project.logger.info("MPS make task parallelism cap set to {} ({}).", resolved.value, resolved.reason)
    }
}
