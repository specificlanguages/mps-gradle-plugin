package com.specificlanguages.buildlogic

import java.io.File
import java.nio.file.Files
import org.gradle.api.GradleException
import org.gradle.testfixtures.ProjectBuilder
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir

class ApiCompatibilityCheckTaskTest {
    @TempDir lateinit var temporaryFolder: File

    private val repo by lazy { GitTestRepo(temporaryFolder) }

    private fun checkApi(targetVersion: String) {
        val projectDir = Files.createTempDirectory(temporaryFolder.toPath(), "project").toFile()
        val project = ProjectBuilder.builder().withProjectDir(projectDir).build()
        project.tasks
            .register("checkApiCompatibility", ApiCompatibilityCheckTask::class.java)
            .get()
            .apply {
                subprojectName.set("app")
                this.targetVersion.set(targetVersion)
                currentApiFile.from(temporaryFolder.resolve("subprojects/app/api/app.api"))
                apiFilePath.set("subprojects/app/api/app.api")
                repositoryRoot.set(temporaryFolder)
            }
            .check()
    }

    @Test
    fun `checks prerelease version bump against latest stable release API`() {
        repo.init()
        repo.write("subprojects/app/api/app.api", "public final class Foo {\n\tpublic final fun bar ()V\n}\n")
        repo.commit("Release 1.0.0")
        repo.git("tag", "app-1.0.0")

        // Breaking API change: remove `bar`.
        repo.write("subprojects/app/api/app.api", "public final class Foo {\n}\n")
        repo.commit("Breaking change")

        checkApi("2.0.0-pre.1")

        val ex = assertThrows<GradleException> { checkApi("1.1.0-pre.1") }
        assertTrue(ex.message!!.contains("major version bump"), ex.message)
    }
}
