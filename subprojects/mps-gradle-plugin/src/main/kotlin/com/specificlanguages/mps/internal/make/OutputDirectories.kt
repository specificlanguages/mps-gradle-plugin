package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.ExtraOutputRules
import com.specificlanguages.mps.deps.ModuleId
import java.io.File
import java.nio.file.Path
import java.util.IdentityHashMap
import org.gradle.api.GradleException

/**
 * Resolves the directories that MPS writes when it makes modules: the standard and facet output directories recorded in
 * each module's `.deps.json` file, plus any configured extra output directories resolved relative to the parent of each
 * module's output root.
 */
internal class OutputDirectories(
    private val pathVariables: Map<String, Path> = emptyMap(),
    private val extraOutputsFor: (LoadedModule) -> List<String> = { emptyList() },
) {
    private data class ResolvedExtraOutput(val moduleId: ModuleId, val relativePath: String, val directory: Path)

    private val resolvedExtraOutputs = IdentityHashMap<LoadedModule, List<ResolvedExtraOutput>>()

    /** The directories that MPS writes when it makes [module], resolved on disk. */
    fun of(module: LoadedModule): List<Path> = outputsOf(module, includeCaches = true, includeClasses = true).distinct()

    /** [of] each of [modules], in that order and without duplicates. */
    fun of(modules: Collection<LoadedModule>): List<File> =
        outputsOf(modules, includeCaches = true, includeClasses = true)

    /**
     * The non-cache directories that MPS writes for [modules] and that an Ant assemble or check step reads: non-cache
     * facet outputs, non-cache configured extra outputs, and (only when [includeClasses] is true, i.e.
     * `BuildMPSPlugin.useMakeTask`) compiled `classes_gen` directories.
     */
    fun assembleInputsOf(modules: Collection<LoadedModule>, includeClasses: Boolean): List<File> =
        outputsOf(modules, includeCaches = false, includeClasses = includeClasses)

    private fun outputsOf(
        modules: Collection<LoadedModule>,
        includeCaches: Boolean,
        includeClasses: Boolean,
    ): List<File> =
        modules
            .flatMap { outputsOf(it, includeCaches = includeCaches, includeClasses = includeClasses) }
            .map { it.toFile() }
            .distinct()

    private fun outputsOf(module: LoadedModule, includeCaches: Boolean, includeClasses: Boolean): List<Path> =
        (module.resolveOutputs(pathVariables) + extraOutputsOf(module).map { it.directory }).filter { dir ->
            val name = dir.fileName?.toString().orEmpty()
            (includeCaches || !name.endsWith(".caches")) && (includeClasses || name != "classes_gen")
        }

    /** The directories that MPS writes for [modules], canonical and deduplicated per module, each with its module. */
    fun writtenDirectories(modules: Collection<LoadedModule>): List<Pair<File, LoadedModule>> =
        modules.flatMap { module ->
            of(module).map { it.toFile().canonicalFile }.distinct().map { it to module }
        }

    /**
     * Sorted distinct relative paths of extra output directories that apply to [modules], keyed by module ID (sorted by
     * module ID for deterministic iteration).
     */
    fun extraOutputPathsByModuleOf(modules: Collection<LoadedModule>): Map<ModuleId, List<String>> =
        modules.flatMap(::extraOutputsOf).groupBy({ it.moduleId }, { it.relativePath }).toSortedMap().mapValues {
            (_, paths) ->
            paths.distinct().sorted()
        }

    /** Distinct resolved extra output directories for [modules], for cleaning. */
    fun extraOutputDirectoriesOf(modules: Collection<LoadedModule>): List<File> =
        modules.flatMap(::extraOutputsOf).map { it.directory.toFile() }.distinct()

    private fun extraOutputsOf(module: LoadedModule): List<ResolvedExtraOutput> =
        resolvedExtraOutputs.computeIfAbsent(module, ::resolveExtraOutputsOf)

    private fun resolveExtraOutputsOf(module: LoadedModule): List<ResolvedExtraOutput> {
        val relativePaths = if (module.isMade) extraOutputsFor(module) else emptyList()
        val outputRoot = if (relativePaths.isNotEmpty()) module.resolveOutputRoot(pathVariables) else null
        val moduleDir = module.moduleDirectory.toAbsolutePath().normalize()
        val normalizedOutputRoot = outputRoot?.toAbsolutePath()?.normalize()
        return when {
            normalizedOutputRoot == null || !normalizedOutputRoot.startsWith(moduleDir) -> emptyList()
            normalizedOutputRoot == moduleDir ->
                throw GradleException(
                    "Cannot resolve extra output directories for module ${module.name}: " +
                        "its output root ($outputRoot) is the module directory itself."
                )
            else -> {
                val baseDir = normalizedOutputRoot.parent
                relativePaths.map { ResolvedExtraOutput(module.id, it, baseDir.resolve(it).normalize()) }
            }
        }
    }

    companion object {
        val STANDARD = OutputDirectories()
    }
}

/** [OutputDirectories] resolving [rules] against language and devkit imports in [graph]. */
internal fun outputDirectories(
    graph: ModuleGraph,
    rules: ExtraOutputRules,
    pathVariables: Map<String, Path> = emptyMap(),
): OutputDirectories =
    OutputDirectories(pathVariables) { module ->
        rules.directoriesFor(
            module.id,
            graph.usedAndEngagedLanguagesOf(module.id),
            graph.usedDevKitsOf(module.id),
        )
    }
