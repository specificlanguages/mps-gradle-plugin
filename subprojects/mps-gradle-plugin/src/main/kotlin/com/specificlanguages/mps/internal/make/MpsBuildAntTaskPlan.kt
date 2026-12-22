package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.BundledDependency
import com.specificlanguages.mps.deps.ResolvedBuildInput
import java.io.File
import org.gradle.api.NamedDomainObjectProvider
import org.gradle.api.tasks.Sync

/**
 * Planned incremental inputs, test report outputs, unknown concepts, and bundled dependencies for an MPS build's
 * `assemble<Name>` or `check<Name>` task.
 */
internal class MpsBuildAntTaskPlan(
    val moduleDescriptors: List<File>,
    val moduleSources: List<ModuleSourceFiles>,
    val moduleOutputs: List<File>,
    val buildInputs: List<ResolvedBuildInput>,
    val testReportFiles: List<File>,
    val unknownConcepts: List<String>,
    private val bundledDependencyMatcher: BundledDependencyMatcher,
) {
    /** The resolve tasks of [bundledDependencies] whose destination is in a listed module of this MPS build. */
    fun bundledDependencyTasks(
        bundledDependencies: Collection<BundledDependency>
    ): List<NamedDomainObjectProvider<Sync>> = bundledDependencyMatcher.resolveTasksOf(bundledDependencies)
}
