package com.specificlanguages.buildlogic

import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault

/**
 * Fails a publication that would not resolve for consumers or would violate release-stability rules. A project
 * dependency is published into the POM with whatever version the dependency project has at build time, so the
 * subproject must not be published with a snapshot or invalid version, while a dependency is a snapshot, while a stable
 * release depends on a prerelease, or while a dependency version is not yet published.
 *
 * Checks that the subproject's own version is a valid publishable version (stable release or prerelease), that every
 * internal dependency is compatible with it (stable releases require stable dependencies; prereleases allow stable or
 * prerelease dependencies), and that every internal dependency is available at the exact referenced version in the
 * repository consumers resolve from.
 */
@DisableCachingByDefault(because = "Queries a remote Maven repository over HTTP")
abstract class CheckPublishedDependenciesTask : DefaultTask() {

    @get:Input abstract val subprojectVersion: Property<String>

    /** Coordinates (`group:name:version`) of the subproject's project dependencies. */
    @get:Input abstract val dependencyCoordinates: ListProperty<String>

    /** Base URL of the Maven repository that consumers resolve the dependencies from. */
    @get:Input abstract val repositoryUrl: Property<String>

    @TaskAction
    fun check() {
        val version = subprojectVersion.get()
        requirePublishableVersion(
            version,
            snapshotMessage =
                "Cannot publish snapshot version $version; run prepareRelease or set a release version first.",
            invalidPrefix = "Cannot publish invalid version",
        )

        val incompatible = incompatibleReleaseDependencies(version, dependencyCoordinates.get())
        val problems = incompatible.values.toMutableList()

        val client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).build()
        for (raw in dependencyCoordinates.get()) {
            if (raw in incompatible) continue
            val dep = DependencyCoordinate.parse(raw)
            val url =
                "${repositoryUrl.get().trimEnd('/')}/${dep.group.replace('.', '/')}/${dep.name}/${dep.version}/" +
                    "${dep.name}-${dep.version}.pom"
            val request = HttpRequest.newBuilder(URI(url)).method("HEAD", HttpRequest.BodyPublishers.noBody()).build()
            val status = client.send(request, HttpResponse.BodyHandlers.discarding()).statusCode()
            when (status) {
                200 -> {}
                404 ->
                    problems.add(
                        "dependency '${dep.name}' version ${dep.version} is not published at ${repositoryUrl.get()}; " +
                            "publish it first (tag '${dep.name}-${dep.version}')."
                    )
                else ->
                    problems.add(
                        "could not verify dependency '${dep.name}' version ${dep.version}: HTTP $status for $url"
                    )
            }
        }

        if (problems.isNotEmpty()) {
            throw GradleException("Cannot publish version $version:\n" + problems.joinToString("\n") { "  - $it" })
        }
    }
}
