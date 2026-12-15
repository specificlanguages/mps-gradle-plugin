package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.modelparser.DevKit
import com.specificlanguages.mps.modelparser.JavaCompile
import com.specificlanguages.mps.modelparser.ModelModule
import com.specificlanguages.mps.modelparser.ModuleDescriptor
import java.io.File
import java.nio.file.Path

/**
 * Resolves the directories that MPS writes when it makes modules: the standard facet directories (output root, classes,
 * plain text, documentation, and tests), each with a `.caches` sibling unless noted.
 */
internal class OutputDirectories {
    /**
     * The directories that MPS writes when it makes [module], where MPS puts them, each with a `.caches` sibling unless
     * noted:
     * - the output root (`source_gen` by default) if the module has a Java facet;
     * - the classes directory, without a sibling, if MPS compiles the module;
     * - the output directory of the plain text facet;
     * - the output directory of the documentation facet, which holds its own caches;
     * - the output directory of the tests facet.
     */
    fun of(module: ModuleDescriptor): List<Path> =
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

    companion object {
        val STANDARD = OutputDirectories()
    }
}
