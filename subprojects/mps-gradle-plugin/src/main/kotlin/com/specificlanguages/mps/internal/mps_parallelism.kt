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

internal const val MAX_PARALLEL_MPS_TASKS_PROPERTY = "com.specificlanguages.mps.maxParallelMpsTasks"
internal const val MPS_TASK_SLOT_SERVICE_NAME = "mpsTaskSlot"

private const val BYTES_PER_GIB = 1024L * 1024L * 1024L
private const val RESERVED_MEMORY_BYTES = 8L * BYTES_PER_GIB
// Default MPS heap (2 GiB) plus 1 GiB JVM and native overhead per concurrent MPS task.
private const val MEMORY_PER_TASK_BYTES = 3L * BYTES_PER_GIB
private const val CPUS_PER_TASK = 4
private const val MIN_PARALLEL_MPS_TASKS = 1

internal data class ResolvedMaxParallelMpsTasks(val value: Int, val reason: String)

internal fun defaultMaxParallelMpsTasks(cpus: Int, physicalMemoryBytes: Long?): Int {
    if (physicalMemoryBytes == null || physicalMemoryBytes <= 0L) return MIN_PARALLEL_MPS_TASKS
    val byCpu = cpus / CPUS_PER_TASK
    val availableMemory = (physicalMemoryBytes - RESERVED_MEMORY_BYTES).coerceAtLeast(0L)
    val byMemory = (availableMemory / MEMORY_PER_TASK_BYTES).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    return maxOf(MIN_PARALLEL_MPS_TASKS, minOf(byCpu, byMemory))
}

internal fun parseMaxParallelMpsTasks(raw: String): Int =
    raw.trim().toIntOrNull()?.takeIf { it >= MIN_PARALLEL_MPS_TASKS }
        ?: throw GradleException(
            "Gradle property '$MAX_PARALLEL_MPS_TASKS_PROPERTY' must be a positive integer, was '$raw'."
        )

internal fun hostPhysicalMemoryBytes(): Long? =
    (ManagementFactory.getOperatingSystemMXBean() as? OperatingSystemMXBean)?.totalMemorySize?.takeIf { it > 0L }

internal fun resolveMaxParallelMpsTasks(project: Project): ResolvedMaxParallelMpsTasks {
    val override = project.providers.gradleProperty(MAX_PARALLEL_MPS_TASKS_PROPERTY).orNull
    if (override != null) {
        val value = parseMaxParallelMpsTasks(override)
        return ResolvedMaxParallelMpsTasks(
            value,
            "Gradle property $MAX_PARALLEL_MPS_TASKS_PROPERTY=${override.trim()}",
        )
    }
    val cpus = Runtime.getRuntime().availableProcessors()
    val memoryBytes = hostPhysicalMemoryBytes()
    val value = defaultMaxParallelMpsTasks(cpus, memoryBytes)
    val memoryDescription =
        if (memoryBytes == null) "unknown"
        else String.format(Locale.ROOT, "%.1f GiB", memoryBytes.toDouble() / BYTES_PER_GIB)
    return ResolvedMaxParallelMpsTasks(value, "default for $cpus CPUs and $memoryDescription memory")
}

/** Caps concurrent MPS-running tasks across the Gradle build to the resolved parallelism limit. */
internal abstract class MpsTaskSlot : BuildService<BuildServiceParameters.None>

/**
 * Registers the shared build service that caps concurrent MPS-running tasks across the Gradle build. Tasks declare
 * their use of it with [usesService][Task.usesService] only: a Gradle project whose plugin classes come from another
 * class loader than those of the Gradle project that registered the service gets a provider of a service whose class
 * differs from its own [MpsTaskSlot].
 */
internal fun registerMpsParallelismService(project: Project): Provider<out BuildService<*>> {
    val resolved = resolveMaxParallelMpsTasks(project)
    return project.gradle.sharedServices.registerIfAbsent(MPS_TASK_SLOT_SERVICE_NAME, MpsTaskSlot::class.java) {
        maxParallelUsages.set(resolved.value)
        project.logger.info("MPS task parallelism cap set to {} ({}).", resolved.value, resolved.reason)
    }
}
