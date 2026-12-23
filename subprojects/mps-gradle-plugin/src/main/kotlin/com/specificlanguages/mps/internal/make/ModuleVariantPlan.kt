package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.BundledDependency
import com.specificlanguages.mps.deps.ModuleId
import java.io.File
import org.gradle.api.NamedDomainObjectProvider
import org.gradle.api.tasks.Sync

/**
 * What a published module exposes to other Gradle projects: the descriptors, sources and make outputs of the module and
 * its export closure, the tasks that build them, and external modules to forward from upstream Gradle projects.
 */
internal class ModuleVariantPlan(
    val moduleId: ModuleId,
    val moduleName: String,
    val files: List<File>,
    val makeTaskNames: List<String>,
    val includesBuildSolutions: Boolean,
    val externalModuleIds: List<ModuleId>,
    private val bundledDependencyMatcher: BundledDependencyMatcher,
) {
    /** The resolve tasks of [bundledDependencies] whose destination is in a module included in this variant. */
    fun bundledDependencyTasks(
        bundledDependencies: Collection<BundledDependency>
    ): List<NamedDomainObjectProvider<Sync>> = bundledDependencyMatcher.resolveTasksOf(bundledDependencies)
}
