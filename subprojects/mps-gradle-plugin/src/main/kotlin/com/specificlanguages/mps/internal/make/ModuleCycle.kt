package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.BundledDependency
import com.specificlanguages.mps.deps.ModuleId
import com.specificlanguages.mps.internal.worker.protocol.GeneratorOptions
import java.io.File
import org.gradle.api.NamedDomainObjectProvider
import org.gradle.api.tasks.Sync

/**
 * A module cycle to make in one make task: either one module or the modules of one module cycle. A language and its
 * generators are made by separate make tasks, unless they are in one module cycle.
 */
internal class ModuleCycle(
    /** `make_<module>`, or `make_<first module>_cycle` for a module cycle, by module name. */
    val gradleTaskName: String,
    /** The name of the MPS build that lists the modules, or the languages of the generators. */
    val mpsBuildName: String,
    /** The names of the modules to make, sorted. */
    val moduleNames: List<String>,
    /** The IDs of the modules to make, in the order of [moduleNames]. */
    val moduleIds: List<ModuleId>,
    val files: MakeTaskFiles,
    /** The generator options of the MPS build. */
    val generatorOptions: GeneratorOptions,
    /** The Java level of the MPS build, if it sets one. */
    val javaLevel: String?,
    /** The names of the module cycle make tasks that make modules that this one loads, which run before it. */
    val predecessors: List<String>,
    /** Whether the task loads a build solution, which the build solution make task makes and must run before it. */
    val runsAfterBuildSolutionMakeTask: Boolean,
    /** Sorted IDs of external modules in the generation closure of the modules to make. */
    val externalModuleIds: List<ModuleId>,
    /** Normalized relative paths of extra output directories for the modules to make, keyed by module ID. */
    val extraOutputPathsByModule: Map<ModuleId, List<String>>,
    /** Extra output directories resolved for the modules to make, for cleaning. */
    val extraOutputDirectories: List<File>,
    private val bundledDependencyMatcher: BundledDependencyMatcher,
) {
    /** The resolve tasks of [bundledDependencies] whose destination is in a module that the task makes or loads. */
    fun bundledDependencyTasks(
        bundledDependencies: Collection<BundledDependency>
    ): List<NamedDomainObjectProvider<Sync>> = bundledDependencyMatcher.resolveTasksOf(bundledDependencies)
}
