package com.specificlanguages.mps.modelparser;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * The descriptor of an MPS solution ({@code .msd}).
 *
 * @param name the name of the solution
 * @param id the module ID
 * @param file the {@code .msd} descriptor file
 * @param dependencies IDs of the modules from {@code dependencies}, grouped by scope ({@link #SCOPE_DEFAULT} when the
 *     {@code scope} attribute is omitted)
 * @param javaFacet the Java facet, or null if the solution has none
 * @param testsFacet the tests facet, or null if the solution has none
 * @param plainTextFacet the plain text facet, or null if the solution has none
 * @param documentationFacet the documentation facet, or null if the solution has none
 * @param modelRootDirectories directories (or jars) that the model roots of the solution point to; paths that start
 *     with a path variable other than {@code ${module}} are left out
 * @param defaultModelRootDirectories the directories of the {@code default} model roots of the solution, the only model
 *     roots whose models the parser supports reading
 * @param outputRoot the directory that MPS generates sources into ({@code generatorOutputPath}), with
 *     {@code ${module}} expanded; by default {@code ${module}/source_gen}, or null if the attribute is blank
 */
public record Solution(
        String name,
        ModuleId id,
        Path file,
        Map<String, List<ModuleId>> dependencies,
        @Nullable JavaFacet javaFacet,
        @Nullable TestsFacet testsFacet,
        @Nullable PlainTextFacet plainTextFacet,
        @Nullable DocumentationFacet documentationFacet,
        List<Path> modelRootDirectories,
        List<Path> defaultModelRootDirectories,
        @Nullable Path outputRoot)
        implements ModelModule {

    public Solution {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(file, "file");
        dependencies = ModuleDescriptors.copyDependencies(dependencies);
        modelRootDirectories = List.copyOf(modelRootDirectories);
        defaultModelRootDirectories = List.copyOf(defaultModelRootDirectories);
    }
}
