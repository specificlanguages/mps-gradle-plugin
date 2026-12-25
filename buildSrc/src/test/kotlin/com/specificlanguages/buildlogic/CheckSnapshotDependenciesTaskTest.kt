package com.specificlanguages.buildlogic

import java.io.File
import org.gradle.api.GradleException
import org.gradle.testfixtures.ProjectBuilder
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir

class CheckSnapshotDependenciesTaskTest {
    @TempDir lateinit var temporaryFolder: File

    private fun checkDependencies(vararg coordinates: String) {
        val project = ProjectBuilder.builder().withProjectDir(temporaryFolder).build()
        project.version = "2.0.0-SNAPSHOT"
        project.tasks
            .register("checkSnapshotDependencies", CheckSnapshotDependenciesTask::class.java)
            .get()
            .apply {
                dependencyCoordinates.set(coordinates.toList())
            }
            .check()
    }

    @Test
    fun `snapshot subproject with no dependencies can prepare a release`() {
        checkDependencies()
    }

    @Test
    fun `release and prerelease dependencies need not be published to prepare a release`() {
        checkDependencies("example.invalid:unpublished:1.0.0", "example.invalid:prerelease:1.1.0-pre.1")
    }

    @Test
    fun `reports every snapshot dependency case-insensitively and excludes release dependencies`() {
        val message =
            assertThrows<GradleException> {
                    checkDependencies(
                        "example:first:1.0.0-SNAPSHOT",
                        "example:released:1.0.0",
                        "example:second:2.0.0-snapshot",
                    )
                }
                .message!!
        assertTrue(message.contains("example:first:1.0.0-SNAPSHOT"))
        assertTrue(message.contains("example:second:2.0.0-snapshot"))
        assertFalse(message.contains("example:released:1.0.0"))
    }

    @Test
    fun `validates release dependency compatibility for stable and prerelease targets`() {
        assertEquals(emptySet<String>(), incompatibleReleaseDependencies("3.0.0", listOf("com.example:lib:1.0.0")).keys)
        assertEquals(
            emptySet<String>(),
            incompatibleReleaseDependencies(
                    "3.0.0-pre.1",
                    listOf("com.example:lib:1.0.0", "com.example:other:1.1.0-pre.1"),
                )
                .keys,
        )
        assertEquals(
            setOf("com.example:lib:1.1.0-pre.1"),
            incompatibleReleaseDependencies("3.0.0", listOf("com.example:lib:1.1.0-pre.1", "com.example:ok:1.0.0"))
                .keys,
        )
        assertEquals(
            setOf("com.example:snap:1.0.0-SNAPSHOT"),
            incompatibleReleaseDependencies(
                    "3.0.0-pre.1",
                    listOf("com.example:snap:1.0.0-SNAPSHOT", "com.example:pre:1.1.0-pre.1"),
                )
                .keys,
        )
    }
}
