package com.specificlanguages.mps.internal.modulemake

import com.specificlanguages.mps.modelparser.JavaCompile
import com.specificlanguages.mps.modelparser.ModuleDescriptor
import com.specificlanguages.mps.modelparser.ModuleKind
import java.nio.file.Path

/** The folders a make of one module (a language, solution or generator) writes. */
internal class ModuleMakeOutputs(
    val sourceGen: Path,
    val sourceGenCaches: Path,
    /** The classes folder, if MPS compiles the module. */
    val classes: Path?,
    /** `test_gen` and `test_gen.caches`, if the module has the tests facet. */
    val testGen: List<Path>,
) {
    val directories: List<Path> get() = listOfNotNull(sourceGen, sourceGenCaches, classes) + testGen
}

/**
 * The folders a make of [module] writes, following MPS defaults: the classes folder is `classes_gen` in the module
 * folder (`generator/classes_gen` for a generator) unless the Java facet sets another, and `source_gen`,
 * `source_gen.caches`, `test_gen` and `test_gen.caches` are next to it (for a language or solution, in the module
 * folder).
 */
internal fun moduleMakeOutputs(module: ModuleDescriptor): ModuleMakeOutputs {
    val classes = module.classesDirectory().orElseGet {
        when (module.kind()) {
            ModuleKind.GENERATOR -> module.moduleDirectory().resolve("generator/classes_gen")
            else -> module.moduleDirectory().resolve("classes_gen")
        }
    }
    val outputParent = if (module.kind() == ModuleKind.GENERATOR) classes.parent else module.moduleDirectory()
    val testGen = listOf(outputParent.resolve("test_gen"), outputParent.resolve("test_gen.caches"))
    return ModuleMakeOutputs(
        sourceGen = outputParent.resolve("source_gen"),
        sourceGenCaches = outputParent.resolve("source_gen.caches"),
        classes = classes.takeIf { module.javaCompile() == JavaCompile.MPS },
        testGen = if (module.hasTestsFacet()) testGen else emptyList(),
    )
}
