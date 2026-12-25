package com.specificlanguages.buildlogic

import java.io.File
import java.nio.file.Files
import org.gradle.api.GradleException
import org.gradle.testfixtures.ProjectBuilder
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir

class TagReleaseTaskTest {
    @TempDir lateinit var temporaryFolder: File

    private val repo by lazy { GitTestRepo(temporaryFolder) }

    private fun git(vararg args: String): String = repo.git(*args)

    private fun initMainRepository(changelog: String) {
        repo.init(branch = "main")
        repo.write("subprojects/app/CHANGELOG.md", changelog)
        repo.commit("Initial")
    }

    private fun tagRelease(version: String) {
        val projectDir = Files.createTempDirectory(temporaryFolder.toPath(), "project").toFile()
        val project = ProjectBuilder.builder().withProjectDir(projectDir).build()
        project.tasks
            .register("tagRelease", TagReleaseTask::class.java)
            .get()
            .apply {
                subprojectName.set("app")
                currentVersion.set(version)
                changelogFile.set(temporaryFolder.resolve("subprojects/app/CHANGELOG.md"))
                repositoryRoot.set(temporaryFolder)
            }
            .tag()
    }

    @Test
    fun `tags stable release when changelog has matching section`() {
        initMainRepository("# Changelog\n\n## 2.0.0\n\n- Release.\n")

        tagRelease("2.0.0")

        assertEquals("app-2.0.0", git("tag", "--list", "app-2.0.0").trim())
    }

    @Test
    fun `rejects stable release when changelog lacks version section`() {
        initMainRepository("# Changelog\n\n## Unreleased\n\n- Change.\n")

        val ex = assertThrows<GradleException> { tagRelease("2.0.0") }
        assertTrue(ex.message!!.contains("2.0.0"), ex.message)
    }

    @Test
    fun `tags prerelease without requiring a version section in changelog`() {
        initMainRepository("# Changelog\n\n## Unreleased\n\n- Preview.\n")

        tagRelease("2.0.0-pre.1")

        assertEquals("app-2.0.0-pre.1", git("tag", "--list", "app-2.0.0-pre.1").trim())
    }

    @Test
    fun `rejects snapshot and invalid versions`() {
        initMainRepository("# Changelog\n\n## Unreleased\n\n- Preview.\n")

        val snap = assertThrows<GradleException> { tagRelease("2.0.0-SNAPSHOT") }
        assertTrue(snap.message!!.contains("snapshot"), snap.message)
        val preSnap = assertThrows<GradleException> { tagRelease("2.0.0-pre.1-SNAPSHOT") }
        assertTrue(preSnap.message!!.contains("snapshot"), preSnap.message)
        val invalid = assertThrows<GradleException> { tagRelease("2.0.0-pre.01") }
        assertTrue(invalid.message!!.contains("invalid release version"), invalid.message)
    }

    @Test
    fun `rejects tagging when tag already exists or branch is not main`() {
        initMainRepository("# Changelog\n\n## Unreleased\n\n- Preview.\n")
        git("tag", "app-2.0.0-pre.1")
        assertThrows<GradleException> { tagRelease("2.0.0-pre.1") }

        git("checkout", "-b", "feature")
        assertThrows<GradleException> { tagRelease("2.0.0-pre.2") }
    }

    @Test
    fun `rejects prerelease whose core version is not greater than latest stable release`() {
        initMainRepository("# Changelog\n\n## 2.0.0\n\n- Release.\n")
        git("tag", "app-2.0.0")

        val ex = assertThrows<GradleException> { tagRelease("2.0.0-pre.1") }
        assertTrue(ex.message!!.contains("2.0.0"), ex.message)
    }
}
