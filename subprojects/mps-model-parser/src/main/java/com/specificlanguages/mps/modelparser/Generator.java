package com.specificlanguages.mps.modelparser;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * The descriptor of an MPS generator, declared inside a language's {@code .mpl} descriptor.
 *
 * @param name the name of the generator
 * @param id the module ID
 * @param file the {@code .mpl} descriptor file of the generator's source language
 * @param sourceLanguage the module ID of the language in whose descriptor the generator is
 * @param dependencies IDs of the modules from {@code dependencies}, grouped by scope ({@link #SCOPE_DEFAULT} when the
 *     {@code scope} attribute is omitted)
 * @param externalTemplateGenerators module IDs of the generators whose templates this generator uses
 *     ({@code external-templates})
 * @param javaFacet the Java facet, or null if the generator has none
 * @param testsFacet the tests facet, or null if the generator has none
 * @param plainTextFacet the plain text facet, or null if the generator has none
 * @param documentationFacet the documentation facet, or null if the generator has none
 * @param modelRootDirectories directories (or jars) that the model roots of the generator point to; paths that start
 *     with a path variable other than {@code ${module}} are left out
 * @param defaultModelRootDirectories the directories of the {@code default} model roots of the generator, the only
 *     model roots whose models the parser supports reading
 * @param outputRoot the directory that MPS generates sources into ({@code generatorOutputPath}), with
 *     {@code ${module}} expanded; by default {@code ${module}/generator/source_gen}, or null if the attribute is blank
 */
public record Generator(
        String name,
        ModuleId id,
        Path file,
        ModuleId sourceLanguage,
        Map<String, List<ModuleId>> dependencies,
        List<ModuleId> externalTemplateGenerators,
        @Nullable JavaFacet javaFacet,
        @Nullable TestsFacet testsFacet,
        @Nullable PlainTextFacet plainTextFacet,
        @Nullable DocumentationFacet documentationFacet,
        List<Path> modelRootDirectories,
        List<Path> defaultModelRootDirectories,
        @Nullable Path outputRoot)
        implements ModelModule {

    public Generator {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(sourceLanguage, "sourceLanguage");
        dependencies = ModuleDescriptors.copyDependencies(dependencies);
        externalTemplateGenerators = List.copyOf(externalTemplateGenerators);
        modelRootDirectories = List.copyOf(modelRootDirectories);
        defaultModelRootDirectories = List.copyOf(defaultModelRootDirectories);
    }
}
