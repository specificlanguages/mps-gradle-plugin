package com.specificlanguages.mpsplatformcache

import java.io.File
import java.nio.file.Path
import javax.inject.Inject
import org.apache.tools.ant.taskdefs.condition.Os
import org.gradle.api.GradleException
import org.gradle.api.artifacts.Configuration
import org.gradle.api.artifacts.ResolvedArtifact
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.file.ArchiveOperations
import org.gradle.api.file.Directory
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.FileSystemOperations
import org.gradle.api.file.ProjectLayout
import org.gradle.api.invocation.Gradle
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.Provider
import org.gradle.api.provider.ProviderFactory
import org.gradle.process.ExecOperations

abstract class MpsPlatformCache
@Inject
constructor(
    private val gradle: Gradle,
    private val execOperations: ExecOperations,
    private val fileSystemOperations: FileSystemOperations,
    private val archiveOperations: ArchiveOperations,
    private val layout: ProjectLayout,
    private val providers: ProviderFactory,
    objects: ObjectFactory,
) {
    val cacheRoot: DirectoryProperty =
        objects
            .directoryProperty()
            .convention(
                providers
                    .gradleProperty("com.specificlanguages.mps-platform-cache.cacheRoot")
                    .map(::expandTilde)
                    .orElse(layout.settingsDirectory.dir("build/mps-platform-cache"))
            )

    fun getMpsRoot(configuration: Provider<out Configuration>): Provider<File> = configuration.map(::getMpsRoot)

    /** The MPS distribution archive that [configuration] resolves to, from which [getMpsRoot] extracts the MPS root. */
    fun getMpsDistribution(configuration: Provider<out Configuration>): Provider<File> = configuration.map {
        getSingleArtifact(it).file
    }

    private fun expandTilde(path: String): Directory? {
        val expandedPath =
            when {
                path == "~" -> System.getProperty("user.home")
                path.startsWith("~/") || path.startsWith("~\\") -> System.getProperty("user.home") + path.substring(1)
                else -> path
            }
        return layout.projectDirectory.dir(expandedPath)
    }

    private fun unzipTo(srcZip: Path, destDir: Path) {
        fileSystemOperations.copy {
            from(archiveOperations.zipTree(srcZip.toFile()))
            into(destDir.toFile())
        }
    }

    private fun getMpsRoot(configuration: Configuration): File {
        // The configuration must resolve to exactly one MPS distribution. The cache location is derived from the
        // resolved artifact's coordinates, so it works whether MPS is declared directly or reached transitively.
        val artifact = getSingleArtifact(configuration)

        val subPath = getMpsFolderPath(getModuleComponentId(artifact, configuration))
        val fullPath = cacheRoot.get().asFile.resolve(subPath)

        ensureExtracted(artifact.file.toPath(), fullPath.toPath(), ::unzipTo)

        return fullPath
    }

    fun getJbrRoot(configuration: Provider<out Configuration>): Provider<File> = configuration.flatMap(::getJbrRoot)

    private fun getJbrRoot(configuration: Configuration): Provider<File> {
        // The configuration must resolve to exactly one JBR archive. The declared dependency may be a marker (e.g.
        // com.jetbrains.mps:mps-jbr) that in turn depends on the actual JBR, so the cache location is derived from the
        // resolved distribution artifact rather than the declared dependency.
        val artifact = getSingleArtifact(configuration)

        val subPath = getJbrFolderPath(getModuleComponentId(artifact, configuration), artifact.classifier)
        val fullPath = cacheRoot.get().asFile.resolve(subPath)

        val extractionType =
            if (Os.isFamily(Os.FAMILY_UNIX)) NativeJbrExtraction::class.java else WindowsJbrExtraction::class.java
        return providers.of(extractionType) {
            parameters.archive.set(artifact.file)
            parameters.directory.set(fullPath)
        }
    }

    private fun getMpsFolderPath(id: ModuleComponentIdentifier): String {
        val commonPath =
            when {
                id.group == "com.jetbrains" && id.module == "mps" -> "mps"
                id.group == "com.jetbrains.mps" && id.module == "mps-prerelease" -> "mps-prerelease"
                else -> "mps-custom" + File.separator + id.group + File.separator + id.module
            }

        return commonPath + File.separator + id.version
    }

    private fun getJbrFolderPath(id: ModuleComponentIdentifier, classifier: String?): String {
        val commonPath =
            when {
                id.group == "com.jetbrains.jdk" && id.module == "jbr_jcef" -> "jbr_jcef"
                id.group == "com.jetbrains.jdk" && id.module == "jbr" -> "jbr"
                else -> "jbr-custom" + File.separator + id.group + File.separator + id.module
            }

        val classifierSuffix = if (classifier.isNullOrEmpty()) "" else "-$classifier"

        return commonPath + File.separator + id.version + classifierSuffix
    }

    private fun ensureExtracted(archive: Path, directory: Path, extract: (Path, Path) -> Unit) {
        try {
            DistributionExtraction().ensureExtracted(archive, directory, extract)
        } catch (e: ExtractionLockTimeoutException) {
            throw GradleException(e.message, e)
        }
    }

    companion object {
        /** Resolve [configuration] to its single artifact, failing with a helpful message otherwise. */
        @Suppress("TooGenericExceptionCaught")
        private fun getSingleArtifact(configuration: Configuration): ResolvedArtifact {
            val resolvedConfiguration = configuration.resolvedConfiguration
            if (resolvedConfiguration.hasError()) {
                try {
                    resolvedConfiguration.rethrowFailure()
                } catch (e: Exception) {
                    // Catches every failure that rethrowFailure throws, not only ResolveException, to name the
                    // configuration.
                    throw IllegalStateException("Could not resolve configuration '${configuration.name}'", e)
                }
            }

            val artifacts = resolvedConfiguration.resolvedArtifacts
            return artifacts.singleOrNull()
                ?: throw IllegalStateException(
                    "Expected configuration '${configuration.name}' to resolve to a single artifact, but it resolved " +
                        "to ${artifacts.size} artifacts"
                )
        }

        /** Return the [ModuleComponentIdentifier] of the module that produced [artifact]. */
        private fun getModuleComponentId(
            artifact: ResolvedArtifact,
            configuration: Configuration,
        ): ModuleComponentIdentifier {
            val id = artifact.id.componentIdentifier
            if (id !is ModuleComponentIdentifier) {
                throw IllegalStateException(
                    "Configuration '${configuration.name}' must resolve to a module artifact. It was resolved to " +
                        "$id instead."
                )
            }
            return id
        }
    }
}
