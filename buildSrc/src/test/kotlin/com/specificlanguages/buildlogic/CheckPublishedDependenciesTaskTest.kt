package com.specificlanguages.buildlogic

import com.sun.net.httpserver.HttpServer
import java.io.File
import java.net.InetSocketAddress
import org.gradle.api.GradleException
import org.gradle.testfixtures.ProjectBuilder
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir

class CheckPublishedDependenciesTaskTest {
    @TempDir lateinit var temporaryFolder: File

    private fun withMockRepository(publishedPaths: Set<String>, block: (String) -> Unit) {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            val status = if (exchange.requestURI.path in publishedPaths) 200 else 404
            exchange.sendResponseHeaders(status, -1)
            exchange.close()
        }
        server.start()
        try {
            block("http://127.0.0.1:${server.address.port}")
        } finally {
            server.stop(0)
        }
    }

    private fun checkPublished(version: String, repoUrl: String, vararg coordinates: String) {
        val project = ProjectBuilder.builder().withProjectDir(temporaryFolder).build()
        project.tasks
            .register("checkPublishedDependencies", CheckPublishedDependenciesTask::class.java)
            .get()
            .apply {
                subprojectVersion.set(version)
                repositoryUrl.set(repoUrl)
                dependencyCoordinates.set(coordinates.toList())
            }
            .check()
    }

    @Test
    fun `allows prerelease subproject with published prerelease dependency`() {
        withMockRepository(setOf("/com/example/lib/1.1.0-pre.1/lib-1.1.0-pre.1.pom")) { url ->
            checkPublished("2.0.0-pre.1", url, "com.example:lib:1.1.0-pre.1")
        }
    }

    @Test
    fun `rejects prerelease subproject when prerelease dependency is not published`() {
        withMockRepository(emptySet()) { url ->
            val ex =
                assertThrows<GradleException> {
                    checkPublished("2.0.0-pre.1", url, "com.example:lib:1.1.0-pre.1")
                }
            assertTrue(ex.message!!.contains("lib-1.1.0-pre.1"), ex.message)
        }
    }

    @Test
    fun `rejects stable release depending on a published prerelease dependency`() {
        withMockRepository(setOf("/com/example/lib/1.1.0-pre.1/lib-1.1.0-pre.1.pom")) { url ->
            val ex =
                assertThrows<GradleException> {
                    checkPublished("2.0.0", url, "com.example:lib:1.1.0-pre.1")
                }
            assertTrue(ex.message!!.contains("1.1.0-pre.1"), ex.message)
            assertTrue(ex.message!!.contains("prerelease"), ex.message)
        }
    }

    @Test
    fun `rejects snapshot and invalid subproject versions`() {
        withMockRepository(emptySet()) { url ->
            assertThrows<GradleException> { checkPublished("2.0.0-SNAPSHOT", url) }
            assertThrows<GradleException> { checkPublished("2.0.0-pre.1-SNAPSHOT", url) }
            assertThrows<GradleException> { checkPublished("2.0.0-pre.01", url) }
        }
    }
}
