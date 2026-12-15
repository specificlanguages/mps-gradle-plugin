package com.specificlanguages.mps.modelparser;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * The descriptor of an MPS language ({@code .mpl}).
 *
 * @param name the namespace of the language
 * @param id the module ID
 * @param file the {@code .mpl} descriptor file
 * @param dependencies IDs of the modules from {@code dependencies}, grouped by scope ({@link #SCOPE_DEFAULT} when the
 *     {@code scope} attribute is omitted)
 * @param extendedLanguages module IDs of the languages that the language extends
 * @param runtimes module IDs of the runtime modules of the language
 * @param generators module IDs of the generators in the descriptor of the language
 * @param javaFacet the Java facet, or null if the language has none
 * @param testsFacet the tests facet, or null if the language has none
 * @param plainTextFacet the plain text facet, or null if the language has none
 * @param documentationFacet the documentation facet, or null if the language has none
 * @param modelRootDirectories directories (or jars) that the model roots of the language point to; paths that start
 *     with a path variable other than {@code ${module}} are left out
 * @param defaultModelRootDirectories the directories of the {@code default} model roots of the language, the only model
 *     roots whose models the parser supports reading
 * @param outputRoot the directory that MPS generates sources into ({@code generatorOutputPath}), with
 *     {@code ${module}} expanded; by default {@code ${module}/source_gen}, or null if the attribute is blank
 */
public record Language(
        String name,
        ModuleId id,
        Path file,
        Map<String, List<ModuleId>> dependencies,
        List<ModuleId> extendedLanguages,
        List<ModuleId> runtimes,
        List<ModuleId> generators,
        @Nullable JavaFacet javaFacet,
        @Nullable TestsFacet testsFacet,
        @Nullable PlainTextFacet plainTextFacet,
        @Nullable DocumentationFacet documentationFacet,
        List<Path> modelRootDirectories,
        List<Path> defaultModelRootDirectories,
        @Nullable Path outputRoot)
        implements ModelModule {

    public Language {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(file, "file");
        dependencies = ModuleDescriptors.copyDependencies(dependencies);
        extendedLanguages = List.copyOf(extendedLanguages);
        runtimes = List.copyOf(runtimes);
        generators = List.copyOf(generators);
        modelRootDirectories = List.copyOf(modelRootDirectories);
        defaultModelRootDirectories = List.copyOf(defaultModelRootDirectories);
    }
}
