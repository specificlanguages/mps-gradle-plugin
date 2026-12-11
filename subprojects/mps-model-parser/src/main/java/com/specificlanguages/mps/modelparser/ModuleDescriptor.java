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
 * @param dependencies IDs of the modules from {@code dependencies}, whatever their scope
 * @param designDependencies IDs of the {@link #dependencies} with scope {@code design}, which MPS uses only to order
 *     generators and leaves off the class path
 * @param generateIntoDependencies IDs of the {@link #dependencies} with scope {@code generate-into}: for a language,
 *     languages it generates into, whose runtimes the code generated from it needs
 * @param externalTemplateGenerators for generators: module IDs of the generators whose templates this generator uses
 *     ({@code external-templates})
 * @param javaFacet the Java facet, or null if the module has none
 * @param testsFacet the tests facet, or null if the module has none
 * @param plainTextFacet the plain text facet, or null if the module has none
 * @param documentationFacet the documentation facet, or null if the module has none
 * @param modelRootDirectories directories (or jars) that the model roots of the module point to; paths that start
 *     with a path macro other than {@code ${module}} are left out
 * @param modelDirectories the directories of the {@code default} model roots of the module, the only model roots that
 *     hold models; the other kinds hold stubs of Java or Kotlin classes and sources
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
        List<String> designDependencies,
        List<String> generateIntoDependencies,
        List<String> extendedLanguages,
        List<String> runtimes,
        List<ModuleDescriptor> generators,
        List<String> externalTemplateGenerators,
        @Nullable JavaFacet javaFacet,
        @Nullable TestsFacet testsFacet,
        @Nullable PlainTextFacet plainTextFacet,
        @Nullable DocumentationFacet documentationFacet,
        List<Path> modelRootDirectories,
        List<Path> modelDirectories,
        List<String> exportedLanguages,
        List<String> exportedSolutions,
        List<String> extendedDevKits,
        @Nullable Path outputRoot) {

    public ModuleDescriptor {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(file, "file");
        dependencies = List.copyOf(dependencies);
        designDependencies = List.copyOf(designDependencies);
        generateIntoDependencies = List.copyOf(generateIntoDependencies);
        extendedLanguages = List.copyOf(extendedLanguages);
        runtimes = List.copyOf(runtimes);
        generators = List.copyOf(generators);
        externalTemplateGenerators = List.copyOf(externalTemplateGenerators);
        modelRootDirectories = List.copyOf(modelRootDirectories);
        modelDirectories = List.copyOf(modelDirectories);
        exportedLanguages = List.copyOf(exportedLanguages);
        exportedSolutions = List.copyOf(exportedSolutions);
        extendedDevKits = List.copyOf(extendedDevKits);
    }

    /** The directory that {@code ${module}} expands to. */
    public Path moduleDirectory() {
        return Objects.requireNonNull(file.getParent(), "parent of file");
    }

    /** The model root directories (or jars) and the Java libraries of this module, without those of its generators. */
    public List<Path> modelRootsAndLibraries() {
        List<Path> result = new ArrayList<>(modelRootDirectories);
        if (javaFacet != null) {
            result.addAll(javaFacet.libraries());
        }
        return result;
    }

    /**
     * Whether the module has a facet that MPS generates models into: a Java, plain text, documentation or tests facet.
     * MPS fails to generate a model of a module without one. The tests facet takes only models with the {@code @tests}
     * stereotype.
     */
    public boolean hasGenerationTarget() {
        return javaFacet != null || plainTextFacet != null || documentationFacet != null || testsFacet != null;
    }

    /** All modules defined by this descriptor: the module itself and its generators. */
    public List<ModuleDescriptor> allModules() {
        List<ModuleDescriptor> result = new ArrayList<>(1 + generators.size());
        result.add(this);
        result.addAll(generators);
        return result;
    }
}
