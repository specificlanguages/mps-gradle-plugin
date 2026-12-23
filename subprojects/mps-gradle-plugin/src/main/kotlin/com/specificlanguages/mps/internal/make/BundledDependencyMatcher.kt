package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.BundledDependency
import java.io.File
import org.gradle.api.NamedDomainObjectProvider
import org.gradle.api.tasks.Sync

/**
 * Finds `mps.bundledDependencies` resolve tasks whose destination directory falls inside a set of MPS module
 * directories.
 */
internal class BundledDependencyMatcher(modules: Collection<LoadedModule>) {
    private val directories: List<File> = modules.map { it.moduleDirectory.toFile().canonicalFile }.distinct()

    private fun matches(directory: File): Boolean {
        val canonical = directory.canonicalFile
        return directories.any(canonical::startsWith)
    }

    /** The resolve tasks of [bundledDependencies] whose destination directory is inside a directory of this matcher. */
    fun resolveTasksOf(bundledDependencies: Collection<BundledDependency>): List<NamedDomainObjectProvider<Sync>> =
        bundledDependencies
            .filter { dependency -> dependency.destinationDir.orNull?.asFile?.let(::matches) ?: false }
            .map { it.resolveTask }
}
