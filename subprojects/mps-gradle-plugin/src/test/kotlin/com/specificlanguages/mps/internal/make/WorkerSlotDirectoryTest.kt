package com.specificlanguages.mps.internal.make

import java.io.File
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class WorkerSlotDirectoryTest {
    @Test
    fun `acquires lowest unused slot directory and reclaims released slots`(@TempDir baseDir: File) {
        WorkerSlotDirectory.acquire(baseDir).use { first ->
            assertEquals(baseDir.resolve("worker-1"), first.directory)
            assertTrue(first.directory.resolve(".lock").isFile)

            WorkerSlotDirectory.acquire(baseDir).use { second ->
                assertEquals(baseDir.resolve("worker-2"), second.directory)
                assertTrue(second.directory.resolve(".lock").isFile)
            }

            // worker-2 was released; worker-1 is still held.
            WorkerSlotDirectory.acquire(baseDir).use { third ->
                assertEquals(baseDir.resolve("worker-2"), third.directory)
            }
        }

        // Now worker-1 is free again.
        WorkerSlotDirectory.acquire(baseDir).use { reclaimed ->
            assertEquals(baseDir.resolve("worker-1"), reclaimed.directory)
        }
    }

    @Test
    fun `wipes config and system subdirectories when acquiring a slot`(@TempDir baseDir: File) {
        val slotDir = baseDir.resolve("worker-1")
        val staleConfig =
            slotDir.resolve("config/options/stale.xml").apply {
                parentFile.mkdirs()
                writeText("stale")
            }
        val staleLog =
            slotDir.resolve("system/log/idea.log").apply {
                parentFile.mkdirs()
                writeText("stale log")
            }

        WorkerSlotDirectory.acquire(baseDir).use { acquired ->
            assertEquals(slotDir, acquired.directory)
            assertTrue(slotDir.resolve(".lock").isFile)
            assertFalse(staleConfig.exists(), "config/ should be deleted when slot is acquired")
            assertFalse(staleLog.exists(), "system/ should be deleted when slot is acquired")
            assertFalse(slotDir.resolve("config").exists())
            assertFalse(slotDir.resolve("system").exists())
        }
    }

    @Test
    fun `isIn compares normalized base directories`(@TempDir baseDir: File) {
        WorkerSlotDirectory.acquire(baseDir).use { acquired ->
            assertTrue(acquired.isIn(baseDir))
            assertTrue(acquired.isIn(baseDir.resolve("nested/..")))
            assertFalse(acquired.isIn(baseDir.resolve("other")))
        }
    }
}
