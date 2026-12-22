package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.deps.BuildProjectDeps
import com.specificlanguages.mps.deps.DevKitDeps
import com.specificlanguages.mps.deps.GeneratorDeps
import com.specificlanguages.mps.deps.LanguageDeps
import com.specificlanguages.mps.deps.ModelModuleDeps
import com.specificlanguages.mps.deps.ModuleDeps
import com.specificlanguages.mps.deps.ModuleDepsFile
import com.specificlanguages.mps.deps.ModuleDepsJson
import com.specificlanguages.mps.deps.ModuleId
import com.specificlanguages.mps.deps.SolutionDeps
import java.io.File
import java.nio.file.Path
import org.gradle.api.GradleException

/**
 * A [ModuleDeps] entry paired with the descriptor file on disk ([file]) that owns it. A language and its owned
 * generators share the same `.mpl` descriptor file.
 */
internal data class LoadedModule(val file: Path, val deps: ModuleDeps) {
    val id: ModuleId
        get() = deps.id()

    val name: String
        get() = deps.name()

    val moduleDirectory: Path
        get() = checkNotNull(file.parent) { "Module descriptor $file has no parent directory." }

    val isMade: Boolean
        get() = (deps as? ModelModuleDeps)?.made() ?: false

    fun resolveSources(pathVariables: Map<String, Path>): List<File> =
        when (deps) {
            is DevKitDeps -> emptyList()
            is ModelModuleDeps ->
                ModuleDeps.resolvePaths(deps.sources(), moduleDirectory, pathVariables).map(Path::toFile)
        }

    fun resolveOutputRoot(pathVariables: Map<String, Path>): Path? =
        when (deps) {
            is DevKitDeps -> null
            is ModelModuleDeps -> ModuleDeps.resolvePathOrNull(deps.outputRoot(), moduleDirectory, pathVariables)
        }

    fun resolveOutputs(pathVariables: Map<String, Path>): List<Path> =
        when (deps) {
            is DevKitDeps -> emptyList()
            is ModelModuleDeps -> ModuleDeps.resolvePaths(deps.outputs(), moduleDirectory, pathVariables)
        }

    /** All module IDs directly referenced by this module's descriptor, model imports, or devkit generation plan. */
    fun referencedModuleIds(): List<ModuleId> =
        when (deps) {
            is LanguageDeps ->
                deps.allDependencies() +
                    deps.extendedLanguages() +
                    deps.runtimes() +
                    deps.generators() +
                    deps.usedLanguages() +
                    deps.importedDevKits() +
                    deps.engagedLanguages()
            is GeneratorDeps ->
                deps.allDependencies() +
                    deps.sourceLanguage() +
                    deps.externalTemplateGenerators() +
                    deps.usedLanguages() +
                    deps.importedDevKits() +
                    deps.engagedLanguages()
            is SolutionDeps ->
                deps.allDependencies() + deps.usedLanguages() + deps.importedDevKits() + deps.engagedLanguages()
            is DevKitDeps ->
                deps.exportedLanguages() +
                    deps.exportedSolutions() +
                    deps.extendedDevKits() +
                    deps.generationPlan()?.planModules().orEmpty() +
                    deps.generationPlan()?.requiredLanguages().orEmpty() +
                    deps.generationPlan()?.requiredGenerators().orEmpty()
        }
}

/**
 * An MPS build project ([BuildProjectDeps]) paired with the build solution directory that owns it, so its relative
 * paths can be resolved.
 */
internal data class LoadedBuildProject(val buildSolutionDirectory: Path, val deps: BuildProjectDeps) {
    val name: String
        get() = deps.name()

    val antBuildScript: Path
        get() = deps.antBuildScript(buildSolutionDirectory)

    fun listedModules(pathVariables: Map<String, Path>) =
        deps.resolveListedModules(buildSolutionDirectory, pathVariables)
}

/**
 * Reads checked-in `<descriptor>.deps.json` files through [read], caching each file once and recording any missing
 * `.deps.json` files so Gradle configuration can succeed when running `updateModuleDeps` on a fresh checkout.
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
     * The [LoadedBuildProject] in [build]'s build solution whose Ant build script matches [build.antBuildScript], or
     * `null` if [build] has no `antBuildScript`, its `.deps.json` is missing, or no MPS build project matches.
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
                buildSolution == null ->
                    "Module deps file for build solution of MPS build ${build.name} not found: " +
                        "${ModuleDepsFile.depsFileFor(build.buildSolutionDescriptor.toPath())}. " +
                        "Run './gradlew updateModuleDeps' to generate it."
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

    /** The graph of [modules]. */
    fun graph(modules: Collection<LoadedModule>): ModuleGraph = ModuleGraph(modules)

    /**
     * The graph of [start] and the modules of [descriptors] that they reach transitively through descriptor
     * dependencies, model imports, and devkit generation plans.
     */
    fun reachableGraph(start: Collection<LoadedModule>, descriptors: Map<ModuleId, File>): ModuleGraph {
        val reached = linkedSetOf<LoadedModule>()
        var next = start.toList()
        while (next.isNotEmpty()) {
            reached.addAll(next)
            next =
                modules(next.flatMap(LoadedModule::referencedModuleIds).mapNotNull(descriptors::get)).filter {
                    it !in reached
                }
        }
        return graph(reached)
    }
}
