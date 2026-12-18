package com.specificlanguages.buildlogic

import javax.inject.Inject
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.TaskAction
import org.gradle.process.ExecOperations

/**
 * A module and the internal modules it depends on, captured at configuration time. [bundledPaths] are the directories
 * of the libraries whose classes are copied into the module's jar; their sources count as the module's own.
 */
data class ModuleInfo(
    val name: String,
    val version: String,
    val path: String,
    val dependencies: Set<String>,
    val bundledPaths: List<String> = emptyList(),
) : java.io.Serializable

/**
 * Requires at least a patch bump over the last stable release for a changed module and all its transitive dependents,
 * and rejects changes since an already-tagged prerelease until the module returns to `-SNAPSHOT` (or bumps further).
 * Tests, Markdown documentation, and build scripts are excluded; dependencies are compared through runtime locks. The
 * runtime lock of a module includes the dependencies of its bundled libraries, so their lockfiles are not compared.
 */
abstract class CheckReleaseVersionsTask @Inject constructor(private val execOperations: ExecOperations) :
    DefaultTask() {

    @get:Input abstract val modules: ListProperty<ModuleInfo>

    @get:Internal abstract val repositoryRoot: DirectoryProperty

    @TaskAction
    fun check() {
        val git = Git(execOperations, repositoryRoot.get().asFile)
        val modules = modules.get()
        val byName = modules.associateBy { it.name }

        val lastReleased = modules.associate { it.name to git.latestReleaseVersion(it.name) }
        val changed = modules.filter { hasChangedSinceRelease(git, it, lastReleased.getValue(it.name)) }.map { it.name }

        val violations = mutableListOf<String>()
        for (changedModule in changed) {
            for (dependent in dependentsClosure(changedModule, byName)) {
                val info = byName.getValue(dependent)
                val baseline = lastReleased.getValue(dependent) ?: continue
                val target = stripSnapshotSuffix(info.version)
                if (bumpLevel(baseline, target) == ChangeLevel.NONE) {
                    val role = if (dependent == changedModule) "module" else "dependent"
                    violations.add(
                        "'$changedModule' changed since its release; $role '$dependent' must be bumped at " +
                            "least a patch over $baseline (currently $target)."
                    )
                }
            }
        }

        for (info in modules) {
            if (!isPrereleaseVersion(info.version)) continue
            val tag = "${info.name}-${info.version}"
            if (!git.tagExists(tag)) continue
            for (dependency in dependenciesClosure(info.name, byName)) {
                val depInfo = byName[dependency] ?: continue
                // Exclude gradle.properties so promoting an upstream prerelease to stable without code changes does
                // not block a downstream module still resting at its prerelease tag.
                if (hasChangedSinceTag(git, depInfo, tag, excludePropertiesFile = true)) {
                    val role = if (dependency == info.name) "module" else "dependent"
                    violations.add(
                        "'$dependency' changed since tag '$tag'; $role '${info.name}' is still at already-tagged " +
                            "version '${info.version}' and must return to '${coreVersion(info.version)}-SNAPSHOT' " +
                            "(or bump to a higher -SNAPSHOT)."
                    )
                }
            }
        }

        if (violations.isNotEmpty()) {
            throw GradleException(
                "Release version check failed:\n" + violations.distinct().joinToString("\n") { "  - $it" }
            )
        }
    }

    private fun hasChangedSinceRelease(git: Git, module: ModuleInfo, lastReleased: String?): Boolean {
        // A module that has never been released is treated as changed: it must be released to carry any fix.
        if (lastReleased == null) return true
        return hasChangedSinceTag(git, module, "${module.name}-$lastReleased", excludePropertiesFile = false)
    }

    private fun hasChangedSinceTag(
        git: Git,
        module: ModuleInfo,
        tag: String,
        excludePropertiesFile: Boolean,
    ): Boolean {
        if (
            module.bundledPaths.any { path ->
                git.changedPaths(tag, "HEAD", path).any {
                    !isExcludedPath(it.removePrefix("$path/"), excludePropertiesFile = false)
                }
            }
        ) {
            return true
        }
        val changedPaths = git.changedPaths(tag, "HEAD", module.path).map { it.removePrefix("${module.path}/") }
        if (changedPaths.any { !isExcludedPath(it, excludePropertiesFile) }) return true
        return "gradle.lockfile" in changedPaths &&
            runtimeDependencies(git, tag, module) != runtimeDependencies(git, "HEAD", module)
    }

    private fun isExcludedPath(path: String, excludePropertiesFile: Boolean): Boolean =
        path == "gradle.lockfile" ||
            (excludePropertiesFile && path == "gradle.properties") ||
            path == "build.gradle.kts" ||
            path == "build.gradle" ||
            path.endsWith(".md") ||
            path.startsWith("src/test/") ||
            path.startsWith("etc/test-projects/")

    private fun runtimeDependencies(git: Git, revision: String, module: ModuleInfo): Set<String> {
        val path = "${module.path}/gradle.lockfile"
        val lockfile = git.readFileAtRevision(revision, path) ?: return emptySet()
        return runtimeLockEntries(lockfile)
    }

    private fun dependentsClosure(module: String, byName: Map<String, ModuleInfo>): Set<String> =
        graphClosure(module) { name -> byName.values.filter { name in it.dependencies }.map { it.name } }

    private fun dependenciesClosure(module: String, byName: Map<String, ModuleInfo>): Set<String> =
        graphClosure(module) { name -> byName[name]?.dependencies.orEmpty() }

    private fun graphClosure(start: String, neighbors: (String) -> Iterable<String>): Set<String> {
        val visited = mutableSetOf<String>()
        val queue = ArrayDeque(listOf(start))
        while (queue.isNotEmpty()) {
            val next = queue.removeFirst()
            if (visited.add(next)) {
                neighbors(next).forEach(queue::add)
            }
        }
        return visited
    }
}
