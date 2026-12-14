package com.specificlanguages.mps.modelparser;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * The descriptor of a module that can hold models, dependencies and facets: a {@link Language}, {@link Generator} or
 * {@link Solution}, as opposed to a {@link DevKit}.
 */
public sealed interface ModelModule extends ModuleDescriptor permits Language, Generator, Solution {

    /**
     * IDs of the modules from {@code dependencies}, grouped by scope ({@link #SCOPE_DEFAULT} when the {@code scope}
     * attribute is omitted).
     */
    Map<String, List<ModuleId>> dependencies();

    /** The Java facet, or null if the module has none. */
    @Nullable JavaFacet javaFacet();

    /** The tests facet, or null if the module has none. */
    @Nullable TestsFacet testsFacet();

    /** The plain text facet, or null if the module has none. */
    @Nullable PlainTextFacet plainTextFacet();

    /** The documentation facet, or null if the module has none. */
    @Nullable DocumentationFacet documentationFacet();

    /**
     * Directories (or jars) that the model roots of the module point to; paths that start with a path variable other
     * than {@code ${module}} are left out.
     */
    List<Path> modelRootDirectories();

    /**
     * The directories of the {@code default} model roots of the module, the only model roots whose models the parser
     * supports reading.
     */
    List<Path> defaultModelRootDirectories();

    /**
     * The directory that MPS generates sources into ({@code generatorOutputPath}), with {@code ${module}} expanded; by
     * default {@code ${module}/generator/source_gen} for a generator and {@code ${module}/source_gen} for a language or
     * solution. Null if the attribute is blank or if the path uses a path variable other than {@code ${module}}. MPS
     * keeps generation caches in a sibling directory with the suffix {@code .caches}.
     */
    @Nullable Path outputRoot();

    /** The IDs of the modules from {@code dependencies} with the given {@code scope}, or an empty list if none. */
    default List<ModuleId> dependencies(String scope) {
        Objects.requireNonNull(scope, "scope");
        return dependencies().getOrDefault(scope, List.of());
    }

    /** The IDs of the modules from {@code dependencies} of every scope. */
    default List<ModuleId> allDependencies() {
        return dependencies().values().stream().flatMap(List::stream).toList();
    }

    /** The model root directories (or jars) and the Java libraries of this module. */
    default List<Path> modelRootsAndLibraries() {
        List<Path> result = new ArrayList<>(modelRootDirectories());
        JavaFacet java = javaFacet();
        if (java != null) {
            result.addAll(java.libraries());
        }
        return List.copyOf(result);
    }

    /**
     * Whether the module has a facet that MPS generates models into: a Java, plain text, documentation or tests facet.
     * MPS fails to generate a model of a module without one. The tests facet takes only models with the {@code @tests}
     * stereotype.
     */
    default boolean hasGenerationTarget() {
        return javaFacet() != null
                || plainTextFacet() != null
                || documentationFacet() != null
                || testsFacet() != null;
    }
}
