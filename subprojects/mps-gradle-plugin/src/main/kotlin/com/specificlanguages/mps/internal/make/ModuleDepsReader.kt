package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.deps.ModuleDepsFile
import com.specificlanguages.mps.deps.ModuleDepsJson
import com.specificlanguages.mps.deps.SolutionDeps
import java.io.File
import org.gradle.api.GradleException

/**
 * Reads checked-in `<descriptor>.deps.json` files through [read], caching each file once and recording any missing
 * `.deps.json` files for existing descriptors so [planMakeTasks] can report them all in one failure.
 */
internal class ModuleDepsReader(private val read: FileReader) {
    private val cache = mutableMapOf<File, List<LoadedModule>?>()
    private val missing = linkedSetOf<File>()

    /** The `<descriptor>.deps.json` files that were requested but did not exist on disk. */
    val missingDepsFiles: List<File>
        get() = missing.toList()

    /** The top-level module described by [descriptorFile], or `null` if its `.deps.json` does not exist. */
    fun module(descriptorFile: File): LoadedModule? = modules(listOf(descriptorFile)).firstOrNull()

    /**
     * All modules (including owned generators) described by [descriptorFiles], without duplicates. Missing `.deps.json`
     * files are recorded in [missingDepsFiles] and omitted from the result.
     */
    fun modules(descriptorFiles: Collection<File>): List<LoadedModule> =
        descriptorFiles
            .flatMap { descriptorFile ->
                val normalized = descriptorFile.absoluteFile.normalize()
                val key = normalized.canonicalFile
                val loaded =
                    if (key in cache) {
                        cache[key]
                    } else {
                        val depsPath = ModuleDepsFile.depsFileFor(normalized.toPath())
                        val depsFile = depsPath.toFile()
                        val bytes = read(depsFile)
                        if (bytes == null) {
                            if (normalized.isFile) {
                                missing.add(depsFile)
                            }
                            cache[key] = null
                            null
                        } else {
                            val parsed = ModuleDepsJson.read(bytes, depsFile.path)
                            val entries = parsed.modules().map { LoadedModule(normalized.toPath(), it) }
                            cache[key] = entries
                            entries
                        }
                    }
                loaded.orEmpty()
            }
            .distinct()

    /** The MPS build projects declared in the build solution at [buildSolutionDescriptor], or empty if missing. */
    fun buildProjectsOf(buildSolutionDescriptor: File): List<LoadedBuildProject> {
        val solution = module(buildSolutionDescriptor) ?: return emptyList()
        val solutionDeps =
            solution.deps as? SolutionDeps
                ?: throw GradleException("$buildSolutionDescriptor is not a solution descriptor.")
        return solutionDeps.buildProjects().map { LoadedBuildProject(solution.moduleDirectory, it) }
    }

    /**
     * The [LoadedBuildProject] in [build]'s build solution whose Ant build script matches
     * [ResolvedMpsBuild.antBuildScript], or `null` if [build] has no `antBuildScript`, its `.deps.json` is missing, or
     * no MPS build project matches.
     */
    fun buildProjectOrNull(build: ResolvedMpsBuild): LoadedBuildProject? {
        val antBuildScript = build.antBuildScript?.canonicalFile ?: return null
        return buildProjectsOf(build.buildSolutionDescriptor).firstOrNull {
            it.antBuildScript.toFile().canonicalFile == antBuildScript
        }
    }

    /** Like [buildProjectOrNull], failing with a descriptive error if no MPS build project matches. */
    fun buildProject(build: ResolvedMpsBuild): LoadedBuildProject {
        buildProjectOrNull(build)?.let {
            return it
        }
        val buildSolution = module(build.buildSolutionDescriptor)
        val message =
            when {
                build.antBuildScript == null ->
                    "MPS build ${build.name} has no antBuildScript, which is needed to make its modules separately."
                !build.buildSolutionDescriptor.isFile ->
                    "Build solution descriptor of MPS build ${build.name} does not exist: " +
                        "${build.buildSolutionDescriptor}"
                buildSolution == null ->
                    "Module deps file for build solution of MPS build ${build.name} not found: " +
                        "${ModuleDepsFile.depsFileFor(build.buildSolutionDescriptor.toPath())}. " +
                        "Run './gradlew updateModuleDeps -Pmps.makeModulesSeparately=false' to generate it."
                else -> {
                    val found =
                        buildProjectsOf(build.buildSolutionDescriptor).joinToString {
                            "${it.name} (${it.antBuildScript})"
                        }
                    "No MPS build project in ${build.buildSolutionDescriptor} has " +
                        "${build.antBuildScript.canonicalFile}, the antBuildScript of MPS build ${build.name}, as its " +
                        "Ant build script. MPS build projects found: ${found.ifEmpty { "none" }}"
                }
            }
        throw GradleException(message)
    }
}
