package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.modelparser.DevKit
import com.specificlanguages.mps.modelparser.JavaCompile
import com.specificlanguages.mps.modelparser.ModelModule
import com.specificlanguages.mps.modelparser.ModuleDescriptor
import java.io.File
import java.nio.file.Path

/**
 * The directories that MPS writes when it makes [module], where MPS puts them, each with a `.caches` sibling unless
 * noted:
 * - the output root (`source_gen` by default) if the module has a Java facet;
 * - the classes directory, without a sibling, if MPS compiles the module;
 * - the output directory of the plain text facet;
 * - the output directory of the documentation facet, which holds its own caches;
 * - the output directory of the tests facet.
 */
internal fun outputDirectoriesOf(module: ModuleDescriptor): List<Path> =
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
 * [outputDirectoriesOf] each of [modules], in that order and without duplicates. The output directories of the
 * generators of a language are not those of the language.
 */
internal fun outputDirectoriesOf(modules: Collection<ModuleDescriptor>): List<File> =
    modules.flatMap(::outputDirectoriesOf).map { it.toFile() }.distinct()

/** The directories that MPS writes for [modules], canonical, each with its module. */
internal fun writtenDirectories(modules: Collection<ModuleDescriptor>): List<Pair<File, ModuleDescriptor>> =
    modules.flatMap { module ->
        outputDirectoriesOf(module).map { it.toFile().canonicalFile to module }
    }
