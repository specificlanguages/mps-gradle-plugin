package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.ExtraOutputRules
import com.specificlanguages.mps.modelparser.DevKit
import com.specificlanguages.mps.modelparser.JavaCompile
import com.specificlanguages.mps.modelparser.ModelModule
import com.specificlanguages.mps.modelparser.ModuleDescriptor
import com.specificlanguages.mps.modelparser.ModuleId
import java.io.File
import java.nio.file.Path
import java.util.IdentityHashMap
import org.gradle.api.GradleException

/**
 * Resolves the directories that MPS writes when it makes modules: the standard facet directories (output root, classes,
 * plain text, documentation, and tests), each with a `.caches` sibling unless noted, plus any configured extra output
 * directories resolved relative to the parent of each module's output root.
 */
internal class OutputDirectories(private val extraOutputsFor: (ModuleDescriptor) -> List<String> = { emptyList() }) {
    private data class ResolvedExtraOutput(val moduleId: ModuleId, val relativePath: String, val directory: Path)

    private val resolvedExtraOutputs = IdentityHashMap<ModuleDescriptor, List<ResolvedExtraOutput>>()

    /**
     * The directories that MPS writes when it makes [module], where MPS puts them, each with a `.caches` sibling unless
     * noted:
     * - the output root (`source_gen` by default) if the module has a Java facet;
     * - the classes directory, without a sibling, if MPS compiles the module;
     * - the output directory of the plain text facet;
     * - the output directory of the documentation facet, which holds its own caches;
     * - the output directory of the tests facet;
     * - any configured extra output directories for [module].
     */
    fun of(module: ModuleDescriptor): List<Path> =
        (standardOutputsOf(module) + extraOutputsOf(module).map { it.directory }).distinct()

    /**
     * [of] each of [modules], in that order and without duplicates. The output directories of the generators of a
     * language are not those of the language.
     */
    fun of(modules: Collection<ModuleDescriptor>): List<File> = modules.flatMap(::of).map { it.toFile() }.distinct()

    /** The directories that MPS writes for [modules], canonical and deduplicated per module, each with its module. */
    fun writtenDirectories(modules: Collection<ModuleDescriptor>): List<Pair<File, ModuleDescriptor>> =
        modules.flatMap { module ->
            of(module).map { it.toFile().canonicalFile }.distinct().map { it to module }
        }

    /**
     * Sorted distinct relative paths of extra output directories that apply to [modules], keyed by module ID (sorted by
     * module ID for deterministic iteration).
     */
    fun extraOutputPathsByModuleOf(modules: Collection<ModuleDescriptor>): Map<ModuleId, List<String>> =
        modules.flatMap(::extraOutputsOf).groupBy({ it.moduleId }, { it.relativePath }).toSortedMap().mapValues {
            (_, paths) ->
            paths.distinct().sorted()
        }

    /** Distinct resolved extra output directories for [modules], for cleaning. */
    fun extraOutputDirectoriesOf(modules: Collection<ModuleDescriptor>): List<File> =
        modules.flatMap(::extraOutputsOf).map { it.directory.toFile() }.distinct()

    private fun standardOutputsOf(module: ModuleDescriptor): List<Path> =
        when (module) {
            is DevKit -> emptyList()
            is ModelModule -> {
                fun withCaches(directory: Path?) =
                    listOfNotNull(directory, directory?.resolveSibling("${directory.fileName}.caches"))
                val javaFacet = module.javaFacet()
                val sources = withCaches(module.outputRoot()?.takeIf { javaFacet != null })
                val classes = listOfNotNull(javaFacet?.takeIf { it.compile() == JavaCompile.MPS }?.classesDirectory())
                val plainText = withCaches(module.plainTextFacet()?.outputDirectory())
                val documentation = listOfNotNull(module.documentationFacet()?.outputDirectory())
                val tests = withCaches(module.testsFacet()?.outputDirectory())
                (sources + classes + plainText + documentation + tests).distinct()
            }
        }

    private fun extraOutputsOf(module: ModuleDescriptor): List<ResolvedExtraOutput> =
        resolvedExtraOutputs.computeIfAbsent(module, ::resolveExtraOutputsOf)

    private fun resolveExtraOutputsOf(module: ModuleDescriptor): List<ResolvedExtraOutput> {
        val relativePaths = if (module.isMade()) extraOutputsFor(module) else emptyList()
        val outputRoot = if (relativePaths.isNotEmpty()) (module as ModelModule).outputRoot() else null
        val moduleDir = module.moduleDirectory().toAbsolutePath().normalize()
        val normalizedOutputRoot = outputRoot?.toAbsolutePath()?.normalize()
        return when {
            normalizedOutputRoot == null || !normalizedOutputRoot.startsWith(moduleDir) -> emptyList()
            normalizedOutputRoot == moduleDir ->
                throw GradleException(
                    "Cannot resolve extra output directories for module ${module.name()}: " +
                        "its output root ($outputRoot) is the module directory itself."
                )
            else -> {
                val baseDir = normalizedOutputRoot.parent
                relativePaths.map { ResolvedExtraOutput(module.id(), it, baseDir.resolve(it).normalize()) }
            }
        }
    }

    companion object {
        val STANDARD = OutputDirectories()
    }
}

/** [OutputDirectories] resolving [rules] against language and devkit imports in [graph]. */
internal fun outputDirectories(graph: ModuleGraph, rules: ExtraOutputRules): OutputDirectories =
    OutputDirectories { module ->
        rules.directoriesFor(
            module.id(),
            graph.usedAndEngagedLanguagesOf(module.id()),
            graph.usedDevKitsOf(module.id()),
        )
    }

/**
 * Whether a make task generates and compiles the module. Devkits, modules whose classes come from elsewhere (`ext`),
 * and modules without a facet that MPS generates into are only loaded.
 */
internal fun ModuleDescriptor.isMade(): Boolean =
    when (this) {
        is DevKit -> false
        is ModelModule -> javaFacet()?.compile() != JavaCompile.EXT && hasGenerationTarget()
    }
