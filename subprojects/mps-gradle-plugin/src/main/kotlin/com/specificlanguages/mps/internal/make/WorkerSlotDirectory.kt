package com.specificlanguages.mps.internal.make

import java.io.File
import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.channels.OverlappingFileLockException
import java.nio.file.Files
import java.nio.file.StandardOpenOption

private const val LOCK_FILE_NAME = ".lock"
private const val CONFIG_DIR_NAME = "config"
private const val SYSTEM_DIR_NAME = "system"

/**
 * An isolated per-worker slot directory (`worker-1`, `worker-2`, ...) inside [baseDirectory], claimed with an exclusive
 * file lock so concurrent worker JVMs do not share MPS `config`, `system`, or `idea.log` directories.
 */
internal class WorkerSlotDirectory
private constructor(
    val baseDirectory: File,
    val directory: File,
    private val channel: FileChannel,
    private val lock: FileLock,
) : AutoCloseable {
    val configDirectory: File
        get() = directory.resolve(CONFIG_DIR_NAME)

    val systemDirectory: File
        get() = directory.resolve(SYSTEM_DIR_NAME)

    /** Whether this slot was acquired directly under [baseDirectory]. */
    fun isIn(baseDirectory: File): Boolean = this.baseDirectory == normalize(baseDirectory)

    override fun close() = releaseLock(channel, lock)

    companion object {
        /**
         * Claims the lowest-numbered free `worker-<n>` subdirectory under [baseDirectory] and clears any leftover
         * `config` and `system` subdirectories from earlier Gradle builds while keeping the lock file open.
         */
        fun acquire(baseDirectory: File): WorkerSlotDirectory {
            val normalizedBase = normalize(baseDirectory)
            var index = 1
            while (true) {
                val acquired = tryAcquireSlot(normalizedBase, index)
                if (acquired != null) return acquired
                index++
            }
        }

        private fun normalize(directory: File): File = directory.absoluteFile.normalize()

        private fun tryAcquireSlot(baseDirectory: File, index: Int): WorkerSlotDirectory? {
            val slotDir = baseDirectory.resolve("worker-$index")
            Files.createDirectories(slotDir.toPath())
            val channel =
                FileChannel.open(
                    slotDir.toPath().resolve(LOCK_FILE_NAME),
                    StandardOpenOption.CREATE,
                    StandardOpenOption.WRITE,
                )
            var handedOff = false
            var lock: FileLock? = null
            try {
                lock = tryLock(channel)
                if (lock == null) return null
                deleteDirectoryIfPresent(slotDir.resolve(CONFIG_DIR_NAME))
                deleteDirectoryIfPresent(slotDir.resolve(SYSTEM_DIR_NAME))
                handedOff = true
                return WorkerSlotDirectory(baseDirectory, slotDir, channel, lock)
            } finally {
                if (!handedOff) releaseLock(channel, lock)
            }
        }

        private fun releaseLock(channel: FileChannel, lock: FileLock?) {
            try {
                if (lock != null && lock.isValid) lock.release()
            } finally {
                channel.close()
            }
        }

        private fun tryLock(channel: FileChannel): FileLock? =
            try {
                channel.tryLock()
            } catch (_: OverlappingFileLockException) {
                null
            }

        private fun deleteDirectoryIfPresent(directory: File) {
            if (directory.exists() && !directory.deleteRecursively()) {
                throw IOException("Failed to clean worker directory $directory.")
            }
        }
    }
}
