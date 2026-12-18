package com.specificlanguages.buildlogic

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SemVerTest {
    @Test
    fun `extracts core major minor patch version`() {
        assertEquals("3.0.0", coreVersion("3.0.0"))
        assertEquals("3.0.0", coreVersion("3.0.0-SNAPSHOT"))
        assertEquals("3.0.0", coreVersion("3.0.0-pre.1"))
        assertEquals("3.0.0", coreVersion("3.0.0+build.1"))
        assertEquals("3.0.0", coreVersion("3.0.0-pre.1+build.1"))
    }

    @Test
    fun `identifies snapshot versions case-insensitively`() {
        assertTrue(isSnapshotVersion("3.0.0-SNAPSHOT"))
        assertTrue(isSnapshotVersion("3.0.0-snapshot"))
        assertTrue(isSnapshotVersion("3.0.0-pre.1-SNAPSHOT"))
        assertFalse(isSnapshotVersion("3.0.0"))
        assertFalse(isSnapshotVersion("3.0.0-pre.1"))
        assertFalse(isSnapshotVersion("3.0.0-SNAPSHOT.1"))
    }

    @Test
    fun `strips snapshot suffix case-insensitively`() {
        assertEquals("3.0.0", stripSnapshotSuffix("3.0.0-SNAPSHOT"))
        assertEquals("3.0.0", stripSnapshotSuffix("3.0.0-snapshot"))
        assertEquals("3.0.0-pre.1", stripSnapshotSuffix("3.0.0-pre.1-SNAPSHOT"))
        assertEquals("3.0.0-pre.1", stripSnapshotSuffix("3.0.0-pre.1"))
        assertEquals("3.0.0", stripSnapshotSuffix("3.0.0"))
    }

    @Test
    fun `classifies stable, prerelease, and publishable versions`() {
        assertTrue(isStableReleaseVersion("3.0.0"))
        assertFalse(isPrereleaseVersion("3.0.0"))
        assertTrue(isPublishableVersion("3.0.0"))

        for (valid in listOf("3.0.0-pre.1", "3.0.0-alpha.0", "3.0.0-rc-1", "3.0.0-pre01", "0.1.0-beta.1-exp")) {
            assertFalse(isStableReleaseVersion(valid), valid)
            assertTrue(isPrereleaseVersion(valid), valid)
            assertTrue(isPublishableVersion(valid), valid)
        }

        for (invalid in
            listOf(
                "3.0.0-SNAPSHOT",
                "3.0.0-snapshot",
                "3.0.0-pre.1-SNAPSHOT",
                "3.0.0-pre.SNAPSHOT",
                "3.0.0-pre.1.snapshot",
                "3.0.0-rcSNAPSHOT",
                "3.0.0-pre.01",
                "3.0.0-01",
                "3.0.0-",
                "3.0.0-.pre.1",
                "3.0.0-pre..1",
                "3.0.0-pre.1.",
                "3.0.0+build.1",
                "3.0.0-pre.1+build.1",
                "3.0.0-bad!id",
                "3.0",
            )) {
            assertFalse(isStableReleaseVersion(invalid), invalid)
            assertFalse(isPrereleaseVersion(invalid), invalid)
            assertFalse(isPublishableVersion(invalid), invalid)
        }
    }

    @Test
    fun `validates prerelease identifiers`() {
        for (valid in listOf("pre.1", "alpha.0", "rc-1", "pre01", "1.2.3", "0")) {
            assertTrue(isValidPrereleaseIdentifier(valid), valid)
        }
        for (invalid in
            listOf(
                "",
                "SNAPSHOT",
                "snapshot",
                "pre.1-SNAPSHOT",
                "pre.SNAPSHOT",
                "pre.1.snapshot",
                "rcSNAPSHOT",
                "pre.01",
                "01",
                ".pre",
                "pre.",
                "a..b",
                "a+b",
                "a b",
            )) {
            assertFalse(isValidPrereleaseIdentifier(invalid), invalid)
        }
    }

    @Test
    fun `computes bump level for prerelease targets against stable baseline`() {
        assertEquals(ChangeLevel.MAJOR, bumpLevel("2.1.2", "3.0.0-pre.1"))
        assertEquals(ChangeLevel.MINOR, bumpLevel("2.1.2", "2.2.0-pre.1"))
        assertEquals(ChangeLevel.PATCH, bumpLevel("2.1.2", "2.1.3-pre.1"))
        assertEquals(ChangeLevel.NONE, bumpLevel("2.1.2", "2.1.2-pre.1"))
        assertEquals(ChangeLevel.NONE, bumpLevel("2.1.2", "2.0.0-pre.1"))
    }

    @Test
    fun `selectLatestRelease ignores prerelease tags and selects highest stable release`() {
        assertEquals("2.1.2", selectLatestRelease(listOf("2.0.0", "2.1.2", "3.0.0-pre.1", "3.0.0-rc.1")))
        assertNull(selectLatestRelease(listOf("0.1.0-pre.1", "1.0.0-alpha.1")))
    }
}
