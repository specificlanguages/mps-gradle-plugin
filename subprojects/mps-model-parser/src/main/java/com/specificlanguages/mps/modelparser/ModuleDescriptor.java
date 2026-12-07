package com.specificlanguages.mps.modelparser;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * The parts of a module descriptor ({@code .mpl}, {@code .msd}, {@code .devkit}, or a generator nested in an
 * {@code .mpl}) that decide which modules a module needs and where it writes. Module references are kept as module
 * IDs.
 *
 * @param file the descriptor file; for a generator, the descriptor of its language
 * @param usedLanguages IDs of the languages from {@code languageVersions}
 * @param externalTemplateGenerators for generators: module IDs of the generators whose templates this generator uses
 *     ({@code external-templates})
 * @param classesDirectory the path of the first {@code classes} entry of the Java facet marked {@code generated="true"},
 *     with {@code ${module}} expanded, or {@code ${module}/classes_gen} for a Java facet without attributes and children,
 *     as MPS does; null if there is neither
 * @param modelRootDirectories directories that the model roots of the module point to
 * @param outputRoot the directory that MPS generates sources into ({@code generatorOutputPath}), with
 *     {@code ${module}} expanded; by default {@code ${module}/generator/source_gen} for a generator and
 *     {@code ${module}/source_gen} for a language or solution. Null for a devkit and if the attribute is blank. MPS
 *     keeps generation caches in a sibling directory with the suffix {@code .caches}.
 */
public record ModuleDescriptor(
        ModuleKind kind,
        String name,
        String id,
        Path file,
        List<String> dependencies,
        List<String> usedLanguages,
        List<String> extendedLanguages,
        List<String> runtimes,
        List<ModuleDescriptor> generators,
        List<String> externalTemplateGenerators,
        JavaCompile javaCompile,
        @Nullable Path classesDirectory,
        boolean hasTestsFacet,
        List<Path> modelRootDirectories,
        List<String> exportedLanguages,
        List<String> exportedSolutions,
        List<String> extendedDevKits,
        @Nullable Path outputRoot) {

    public ModuleDescriptor {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(javaCompile, "javaCompile");
        dependencies = List.copyOf(dependencies);
        usedLanguages = List.copyOf(usedLanguages);
        extendedLanguages = List.copyOf(extendedLanguages);
        runtimes = List.copyOf(runtimes);
        generators = List.copyOf(generators);
        externalTemplateGenerators = List.copyOf(externalTemplateGenerators);
        modelRootDirectories = List.copyOf(modelRootDirectories);
        exportedLanguages = List.copyOf(exportedLanguages);
        exportedSolutions = List.copyOf(exportedSolutions);
        extendedDevKits = List.copyOf(extendedDevKits);
    }

    /** The directory that {@code ${module}} expands to. */
    public Path moduleDirectory() {
        return Objects.requireNonNull(file.getParent(), "parent of file");
    }

    /** All modules defined by this descriptor: the module itself and its generators. */
    public List<ModuleDescriptor> allModules() {
        List<ModuleDescriptor> result = new ArrayList<>(1 + generators.size());
        result.add(this);
        result.addAll(generators);
        return result;
    }
}
