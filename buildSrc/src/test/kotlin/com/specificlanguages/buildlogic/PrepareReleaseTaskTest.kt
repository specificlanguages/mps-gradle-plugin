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

class PrepareReleaseTaskTest {
    @TempDir lateinit var temporaryFolder: File

    private val repo by lazy { GitTestRepo(temporaryFolder) }

    private fun git(vararg args: String): String = repo.git(*args)

    private fun write(path: String, content: String) = repo.write(path, content)

    private fun read(path: String) = repo.read(path)

    private fun commit() = repo.commit()

    private fun wrapper(gradleVersion: String) =
        "distributionUrl=https\\://services.gradle.org/distributions/gradle-$gradleVersion-bin.zip\n"

    private val changelogHeader = "# Changelog\n\n"

    /** A repository with `app` 1.0.0 released, depending on project `lib` and external `ext:direct`. */
    private fun releasedRepository() {
        repo.init()
        write("gradle/wrapper/gradle-wrapper.properties", wrapper("9.6.1"))
        write("subprojects/lib/gradle.properties", "version=1.0.0\n")
        write("subprojects/app/gradle.properties", "version=1.0.0\n")
        write(
            "subprojects/app/gradle.lockfile",
            "ext:direct:1.0=runtimeClasspath\next:transitive:1.0=runtimeClasspath\next:test:1.0=testRuntimeClasspath\n",
        )
        write("subprojects/app/CHANGELOG.md", "$changelogHeader## 1.0.0\n\n- Initial.\n")
        commit()
        git("tag", "app-1.0.0")
    }

    private fun prepareRelease(
        version: String,
        prereleaseId: String? = null,
        dependencyCoordinates: List<String> = emptyList(),
    ) {
        val projectDir = Files.createTempDirectory(temporaryFolder.toPath(), "project").toFile()
        val project = ProjectBuilder.builder().withProjectDir(projectDir).build()
        project.tasks
            .register("prepareRelease", PrepareReleaseTask::class.java)
            .get()
            .apply {
                subprojectName.set("app")
                currentVersion.set(version)
                if (prereleaseId != null) {
                    prerelease.set(prereleaseId)
                }
                this.dependencyCoordinates.set(dependencyCoordinates)
                changelogFile.set(temporaryFolder.resolve("subprojects/app/CHANGELOG.md"))
                propertiesFile.set(temporaryFolder.resolve("subprojects/app/gradle.properties"))
                repositoryRoot.set(temporaryFolder)
                subprojectPath.set("subprojects/app")
                directDependencies.set(setOf("ext:direct", "ext:test"))
                projectDependencyPaths.set(mapOf("lib" to "subprojects/lib"))
            }
            .prepare()
    }

    @Test
    fun `lists changed project and direct runtime dependencies and a Gradle minor update`() {
        releasedRepository()
        write("gradle/wrapper/gradle-wrapper.properties", wrapper("9.8.2"))
        write("subprojects/lib/gradle.properties", "version=1.1.0\n")
        write(
            "subprojects/app/gradle.lockfile",
            "ext:direct:2.0=runtimeClasspath\next:transitive:2.0=runtimeClasspath\next:test:2.0=testRuntimeClasspath\n",
        )
        write("subprojects/app/gradle.properties", "version=1.0.1-SNAPSHOT\n")
        write(
            "subprojects/app/CHANGELOG.md",
            "$changelogHeader## Unreleased\n\n### Dependency updates\n\n" +
                "- lib 1.1.0-SNAPSHOT, with a fix.\n\n## 1.0.0\n\n- Initial.\n",
        )
        commit()

        prepareRelease("1.0.1-SNAPSHOT")

        assertEquals(
            "$changelogHeader## 1.0.1\n\n### Dependency updates\n\n" +
                "- lib 1.1.0, with a fix.\n" +
                "- Gradle 9.8.2. The plugin is built with this Gradle version and may not work with older ones.\n" +
                "- ext:direct 2.0\n\n## 1.0.0\n\n- Initial.\n",
            read("subprojects/app/CHANGELOG.md"),
        )
        assertEquals("version=1.0.1\n", read("subprojects/app/gradle.properties"))
        assertEquals("", git("status", "--porcelain", "--", "subprojects"))
    }

    @Test
    fun `dependency updates alone create the release section and Gradle patch updates are not listed`() {
        releasedRepository()
        write("gradle/wrapper/gradle-wrapper.properties", wrapper("9.6.2"))
        write("subprojects/app/gradle.lockfile", "ext:direct:1.1=runtimeClasspath\n")
        write("subprojects/app/gradle.properties", "version=1.0.1-SNAPSHOT\n")
        commit()

        prepareRelease("1.0.1-SNAPSHOT")

        assertEquals(
            "$changelogHeader## 1.0.1\n\n### Dependency updates\n\n- ext:direct 1.1\n\n## 1.0.0\n\n- Initial.\n",
            read("subprojects/app/CHANGELOG.md"),
        )
    }

    @Test
    fun `prepares prerelease from snapshot without modifying changelog`() {
        releasedRepository()
        val changelog = "$changelogHeader## Unreleased\n\n- Preview feature.\n\n## 1.0.0\n\n- Initial.\n"
        write("subprojects/app/gradle.properties", "version=2.0.0-SNAPSHOT\n")
        write("subprojects/app/CHANGELOG.md", changelog)
        commit()

        prepareRelease("2.0.0-SNAPSHOT", prereleaseId = "pre.1")

        assertEquals("version=2.0.0-pre.1\n", read("subprojects/app/gradle.properties"))
        assertEquals(changelog, read("subprojects/app/CHANGELOG.md"))
        assertEquals("chore(app): release 2.0.0-pre.1", git("log", "-1", "--pretty=%s").trim())
        assertEquals("", git("status", "--porcelain", "--", "subprojects"))
    }

    @Test
    fun `repeating prerelease preparation when already untagged is idempotent`() {
        releasedRepository()
        val changelog = "$changelogHeader## Unreleased\n\n- Preview feature.\n\n## 1.0.0\n\n- Initial.\n"
        write("subprojects/app/gradle.properties", "version=2.0.0-pre.1\n")
        write("subprojects/app/CHANGELOG.md", changelog)
        commit()
        val headBefore = git("rev-parse", "HEAD").trim()

        prepareRelease("2.0.0-pre.1", prereleaseId = "pre.1")

        assertEquals(headBefore, git("rev-parse", "HEAD").trim())
        assertEquals("version=2.0.0-pre.1\n", read("subprojects/app/gradle.properties"))
        assertEquals(changelog, read("subprojects/app/CHANGELOG.md"))
    }

    @Test
    fun `advances directly from a resting prerelease to the next prerelease`() {
        releasedRepository()
        val changelog = "$changelogHeader## Unreleased\n\n- Preview feature.\n\n## 1.0.0\n\n- Initial.\n"
        write("subprojects/app/gradle.properties", "version=2.0.0-pre.1\n")
        write("subprojects/app/CHANGELOG.md", changelog)
        commit()
        git("tag", "app-2.0.0-pre.1")

        prepareRelease("2.0.0-pre.1", prereleaseId = "pre.2")

        assertEquals("version=2.0.0-pre.2\n", read("subprojects/app/gradle.properties"))
        assertEquals(changelog, read("subprojects/app/CHANGELOG.md"))
        assertEquals("chore(app): release 2.0.0-pre.2", git("log", "-1", "--pretty=%s").trim())
    }

    @Test
    fun `promotes directly from a resting prerelease to the stable release`() {
        releasedRepository()
        write("subprojects/lib/gradle.properties", "version=1.1.0\n")
        write("subprojects/app/gradle.properties", "version=2.0.0-pre.1\n")
        write(
            "subprojects/app/CHANGELOG.md",
            "$changelogHeader## Unreleased\n\n- Preview feature.\n\n## 1.0.0\n\n- Initial.\n",
        )
        commit()
        git("tag", "app-2.0.0-pre.1")

        prepareRelease("2.0.0-pre.1", dependencyCoordinates = listOf("com.example:lib:1.1.0"))

        assertEquals("version=2.0.0\n", read("subprojects/app/gradle.properties"))
        assertEquals(
            "$changelogHeader## 2.0.0\n\n- Preview feature.\n\n### Dependency updates\n\n- lib 1.1.0\n\n## 1.0.0\n\n- Initial.\n",
            read("subprojects/app/CHANGELOG.md"),
        )
        assertEquals("chore(app): release 2.0.0", git("log", "-1", "--pretty=%s").trim())
    }

    @Test
    fun `rejects invalid prerelease identifiers`() {
        releasedRepository()
        write("subprojects/app/gradle.properties", "version=2.0.0-SNAPSHOT\n")
        commit()

        for (invalid in listOf("", "SNAPSHOT", "pre.1-SNAPSHOT", "pre.01", "bad!id")) {
            val ex = assertThrows<GradleException> { prepareRelease("2.0.0-SNAPSHOT", prereleaseId = invalid) }
            assertTrue(ex.message!!.contains("Invalid prerelease identifier"), ex.message)
        }
    }

    @Test
    fun `rejects combined prerelease snapshot version in gradle properties`() {
        releasedRepository()
        write("subprojects/app/gradle.properties", "version=2.0.0-pre.1-SNAPSHOT\n")
        commit()

        val ex = assertThrows<GradleException> { prepareRelease("2.0.0-pre.1-SNAPSHOT") }
        assertTrue(ex.message!!.contains("2.0.0-SNAPSHOT"), ex.message)
    }

    @Test
    fun `rejects prerelease whose core version is not greater than latest stable release`() {
        releasedRepository()

        val ex = assertThrows<GradleException> { prepareRelease("1.0.0", prereleaseId = "pre.1") }
        assertTrue(ex.message!!.contains("1.0.0"), ex.message)
    }

    @Test
    fun `rejects already tagged prerelease`() {
        releasedRepository()
        write("subprojects/app/gradle.properties", "version=2.0.0-SNAPSHOT\n")
        commit()
        git("tag", "app-2.0.0-pre.1")

        val ex = assertThrows<GradleException> { prepareRelease("2.0.0-SNAPSHOT", prereleaseId = "pre.1") }
        assertTrue(ex.message!!.contains("app-2.0.0-pre.1"), ex.message)
    }

    @Test
    fun `prerelease allows prerelease project dependencies while stable release rejects them`() {
        releasedRepository()
        write("subprojects/app/gradle.properties", "version=2.0.0-SNAPSHOT\n")
        write("subprojects/app/CHANGELOG.md", "$changelogHeader## Unreleased\n\n- Feature.\n\n## 1.0.0\n\n- Initial.\n")
        commit()

        prepareRelease(
            "2.0.0-SNAPSHOT",
            prereleaseId = "pre.1",
            dependencyCoordinates = listOf("com.example:lib:1.1.0-pre.1"),
        )
        assertEquals("version=2.0.0-pre.1\n", read("subprojects/app/gradle.properties"))

        val ex =
            assertThrows<GradleException> {
                prepareRelease("2.0.0-pre.1", dependencyCoordinates = listOf("com.example:lib:1.1.0-pre.1"))
            }
        assertTrue(ex.message!!.contains("com.example:lib:1.1.0-pre.1"), ex.message)
    }
}
