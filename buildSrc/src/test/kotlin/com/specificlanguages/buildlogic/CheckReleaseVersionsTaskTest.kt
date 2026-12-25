package com.specificlanguages.buildlogic

import java.io.File
import java.nio.file.Files
import org.gradle.api.GradleException
import org.gradle.testfixtures.ProjectBuilder
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir

class CheckReleaseVersionsTaskTest {
    @TempDir lateinit var temporaryFolder: File

    private fun subproject(name: String, vararg dependencies: String) =
        SubprojectInfo(name, "1.0.0", "subprojects/$name", dependencies.toSet())

    private val chain =
        listOf(
            subproject("library"),
            subproject("middle", "library"),
            subproject("consumer", "middle"),
            subproject("unrelated"),
        )

    /** [chain] in which `middle` bundles the library in `subprojects/parser`. */
    private val bundlingChain = chain.map {
        if (it.name == "middle") it.copy(bundledPaths = listOf("subprojects/parser")) else it
    }

    private val repo by lazy { GitTestRepo(temporaryFolder) }

    private fun git(vararg args: String) {
        repo.git(*args)
    }

    private fun write(path: String, content: String) = repo.write(path, content)

    private fun commit() = repo.commit()

    private fun releasedRepository(subprojects: List<SubprojectInfo> = chain) {
        repo.init()
        subprojects.forEach {
            write("${it.path}/src/main/example.txt", "source")
            write("${it.path}/gradle.lockfile", "example:dependency:1.0=runtimeClasspath\n")
        }
        commit()
        subprojects.forEach { git("tag", "${it.name}-1.0.0") }
    }

    private fun checkVersions(versions: List<SubprojectInfo> = chain) {
        val projectDir = Files.createTempDirectory(temporaryFolder.toPath(), "project").toFile()
        val project = ProjectBuilder.builder().withProjectDir(projectDir).build()
        project.tasks
            .register("checkReleaseVersions", CheckReleaseVersionsTask::class.java)
            .get()
            .apply {
                repositoryRoot.set(temporaryFolder)
                subprojects.set(versions)
            }
            .check()
    }

    private fun assertRequiredBumps(expected: Set<String>, subprojects: List<SubprojectInfo> = chain) {
        val message = assertThrows<GradleException> { checkVersions(subprojects) }.message!!
        val affected =
            Regex("(?:subproject|dependent) '([^']+)' must be bumped")
                .findAll(message)
                .map { it.groupValues[1] }
                .toList()
        assertEquals(expected, affected.toSet(), message)
        assertEquals(expected.size, affected.size, message)
    }

    @Test
    fun `source change requires the subproject itself to be bumped`() {
        releasedRepository()
        write("subprojects/unrelated/src/main/example.txt", "changed")
        commit()
        assertRequiredBumps(setOf("unrelated"))
    }

    @Test
    fun `runtime lock change reaches all transitive dependents`() {
        releasedRepository()
        write("subprojects/library/gradle.lockfile", "example:dependency:1.1=runtimeClasspath\n")
        commit()
        assertRequiredBumps(setOf("library", "middle", "consumer"))
    }

    @Test
    fun `changes propagate to dependents but not dependencies`() {
        releasedRepository()
        write("subprojects/middle/src/main/example.txt", "changed")
        commit()
        assertRequiredBumps(setOf("middle", "consumer"))
    }

    @Test
    fun `diamond reaches both branches and their shared dependent once`() {
        val subprojects =
            listOf(
                subproject("library"),
                subproject("left", "library"),
                subproject("right", "library"),
                subproject("consumer", "left", "right"),
                subproject("unrelated"),
            )
        releasedRepository(subprojects)
        write("subprojects/library/src/main/example.txt", "changed")
        commit()
        assertRequiredBumps(setOf("library", "left", "right", "consumer"), subprojects)
    }

    @Test
    @Timeout(10)
    fun `cycles and self dependencies terminate and include each affected subproject once`() {
        val subprojects =
            listOf(
                subproject("library", "library", "middle"),
                subproject("middle", "library"),
                subproject("consumer", "middle"),
                subproject("unrelated"),
            )
        releasedRepository(subprojects)
        write("subprojects/library/src/main/example.txt", "changed")
        commit()
        assertRequiredBumps(setOf("library", "middle", "consumer"), subprojects)
    }

    @Test
    fun `source change of a bundled library requires the bundling subproject and its dependents to be bumped`() {
        releasedRepository(bundlingChain)
        write("subprojects/parser/src/main/example.txt", "source")
        commit()
        git("tag", "-f", "middle-1.0.0")
        git("tag", "-f", "consumer-1.0.0")
        write("subprojects/parser/src/main/example.txt", "changed")
        commit()
        assertRequiredBumps(setOf("middle", "consumer"), bundlingChain)
    }

    @Test
    fun `tests and Markdown of a bundled library need no bumps`() {
        releasedRepository(bundlingChain)
        write("subprojects/parser/src/test/Test.java", "test")
        write("subprojects/parser/README.md", "Usage")
        write("subprojects/parser/build.gradle.kts", "testImplementation(\"example:test:2.0\")")
        commit()
        checkVersions(bundlingChain)
    }

    @Test
    fun `bumps satisfy the policy`() {
        releasedRepository()
        write("subprojects/library/gradle.lockfile", "example:dependency:1.1=runtimeClasspath\n")
        commit()
        checkVersions(chain.map { if (it.name == "unrelated") it else it.copy(version = "1.0.1-SNAPSHOT") })
    }

    @Test
    fun `unchanged releases need no bumps`() {
        releasedRepository()
        checkVersions()
    }

    @Test
    fun `tests fixtures build scripts and Markdown need no bumps`() {
        releasedRepository()
        write("subprojects/library/src/test/Test.kt", "test")
        write("subprojects/library/etc/test-projects/fixture/build.gradle.kts", "fixture")
        write("subprojects/library/build.gradle.kts", "testImplementation(\"example:test:2.0\")")
        write("subprojects/library/README.md", "Usage")
        write("subprojects/library/CHANGELOG.md", "Changelog")
        commit()
        checkVersions()
    }

    @Test
    fun `test and compile only lock changes need no bumps`() {
        releasedRepository()
        write(
            "subprojects/library/gradle.lockfile",
            """
            example:dependency:1.0=compileClasspath,runtimeClasspath,testRuntimeClasspath
            example:optional:2.0=compileClasspath,testCompileClasspath,testRuntimeClasspath
            example:test:2.0=testCompileClasspath,testRuntimeClasspath
            empty=annotationProcessor
            """
                .trimIndent(),
        )
        commit()
        checkVersions()
    }

    @Test
    fun `removing a runtime dependency requires bumps`() {
        releasedRepository()
        write("subprojects/library/gradle.lockfile", "example:dependency:1.0=compileClasspath\n")
        commit()
        assertRequiredBumps(setOf("library", "middle", "consumer"))
    }

    @Test
    fun `introducing a runtime lockfile requires bumps`() {
        releasedRepository()
        temporaryFolder.resolve("subprojects/library/gradle.lockfile").delete()
        commit()
        git("tag", "-f", "library-1.0.0")
        write("subprojects/library/gradle.lockfile", "example:dependency:1.0=runtimeClasspath\n")
        commit()
        assertRequiredBumps(setOf("library", "middle", "consumer"))
    }

    @Test
    fun `tagged prerelease passes at its tag commit`() {
        releasedRepository()
        write("subprojects/unrelated/src/main/example.txt", "changed")
        commit()
        git("tag", "unrelated-2.0.0-pre.1")

        checkVersions(chain.map { if (it.name == "unrelated") it.copy(version = "2.0.0-pre.1") else it })
    }

    @Test
    fun `code change after a tagged prerelease fails until returned to snapshot`() {
        releasedRepository()
        write("subprojects/unrelated/src/main/example.txt", "preview")
        commit()
        git("tag", "unrelated-2.0.0-pre.1")

        write("subprojects/unrelated/src/main/example.txt", "after preview")
        commit()

        val prereleaseSubprojects = chain.map { if (it.name == "unrelated") it.copy(version = "2.0.0-pre.1") else it }
        val message = assertThrows<GradleException> { checkVersions(prereleaseSubprojects) }.message!!
        assertTrue(message.contains("unrelated-2.0.0-pre.1"), message)
        assertTrue(message.contains("2.0.0-SNAPSHOT"), message)

        val snapshotSubprojects = chain.map { if (it.name == "unrelated") it.copy(version = "2.0.0-SNAPSHOT") else it }
        checkVersions(snapshotSubprojects)
    }

    @Test
    fun `dependency code change after a dependent's tagged prerelease fails until dependent returns to snapshot`() {
        releasedRepository()
        write("subprojects/library/src/main/example.txt", "preview")
        commit()
        git("tag", "library-1.1.0-pre.1")
        git("tag", "middle-1.1.0-pre.1")
        git("tag", "consumer-1.1.0-pre.1")

        write("subprojects/library/src/main/example.txt", "after preview")
        commit()

        // Suppose library moved back to SNAPSHOT, but middle and consumer stayed at their tagged prereleases.
        val partialSnapshot = chain.map {
            when (it.name) {
                "library" -> it.copy(version = "1.1.0-SNAPSHOT")
                "middle",
                "consumer" -> it.copy(version = "1.1.0-pre.1")
                else -> it
            }
        }
        val message = assertThrows<GradleException> { checkVersions(partialSnapshot) }.message!!
        assertTrue(message.contains("middle-1.1.0-pre.1"), message)
        assertTrue(message.contains("consumer-1.1.0-pre.1"), message)

        val allSnapshot = chain.map { if (it.name == "unrelated") it else it.copy(version = "1.1.0-SNAPSHOT") }
        checkVersions(allSnapshot)
    }

    @Test
    fun `bundled library source change after a tagged prerelease fails until returned to snapshot`() {
        releasedRepository(bundlingChain)
        write("subprojects/parser/src/main/example.txt", "preview")
        commit()
        git("tag", "middle-1.1.0-pre.1")
        git("tag", "consumer-1.1.0-pre.1")

        write("subprojects/parser/src/main/example.txt", "after preview")
        commit()

        val prereleaseSubprojects = bundlingChain.map {
            if (it.name == "middle" || it.name == "consumer") it.copy(version = "1.1.0-pre.1") else it
        }
        val message = assertThrows<GradleException> { checkVersions(prereleaseSubprojects) }.message!!
        assertTrue(message.contains("middle-1.1.0-pre.1"), message)
        assertTrue(message.contains("consumer-1.1.0-pre.1"), message)
    }

    @Test
    fun `promoting an upstream prerelease to stable does not fail a resting downstream prerelease`() {
        releasedRepository()
        write("subprojects/library/src/main/example.txt", "preview")
        write("subprojects/library/gradle.properties", "version=1.1.0-pre.1\n")
        write("subprojects/middle/gradle.properties", "version=1.1.0-pre.1\n")
        write("subprojects/consumer/gradle.properties", "version=1.1.0-pre.1\n")
        commit()
        git("tag", "library-1.1.0-pre.1")
        git("tag", "middle-1.1.0-pre.1")
        git("tag", "consumer-1.1.0-pre.1")

        // Upstream promotes 1.1.0-pre.1 -> 1.1.0 without changing source or runtime lockfile.
        write("subprojects/library/gradle.properties", "version=1.1.0\n")
        write("subprojects/library/CHANGELOG.md", "## 1.1.0\n\n- Release.\n")
        commit()

        val subprojects = chain.map {
            when (it.name) {
                "library" -> it.copy(version = "1.1.0")
                "middle",
                "consumer" -> it.copy(version = "1.1.0-pre.1")
                else -> it
            }
        }
        checkVersions(subprojects)
    }

    @Test
    fun `runtime lockfile change after a tagged prerelease fails while compile-only change passes`() {
        releasedRepository()
        write("subprojects/unrelated/src/main/example.txt", "preview")
        commit()
        git("tag", "unrelated-2.0.0-pre.1")

        val prereleaseSubprojects = chain.map { if (it.name == "unrelated") it.copy(version = "2.0.0-pre.1") else it }

        // Compile-only / test-only lockfile addition should pass.
        write(
            "subprojects/unrelated/gradle.lockfile",
            "example:dependency:1.0=runtimeClasspath\nexample:optional:2.0=compileClasspath,testRuntimeClasspath\n",
        )
        commit()
        checkVersions(prereleaseSubprojects)

        // Runtime lockfile change should fail until returned to SNAPSHOT.
        write("subprojects/unrelated/gradle.lockfile", "example:dependency:1.1=runtimeClasspath\n")
        commit()
        val message = assertThrows<GradleException> { checkVersions(prereleaseSubprojects) }.message!!
        assertTrue(message.contains("unrelated-2.0.0-pre.1"), message)
        assertTrue(message.contains("2.0.0-SNAPSHOT"), message)
    }
}
