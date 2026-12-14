package com.specificlanguages.mps.modelparser;

import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * The Java facet of a module ({@code <facet type="java">}): how MPS compiles the module and which classes it adds.
 *
 * @param classesDirectory the path of the first {@code classes} entry marked {@code generated="true"}, with
 *     {@code ${module}} expanded, or {@code ${module}/classes_gen} for a facet without attributes and children, as MPS
 *     does; null if there is neither or if the path uses a path variable other than {@code ${module}}
 * @param libraries jars and directories of the {@code <library>} entries; paths that start with a path variable other
 *     than {@code ${module}} are left out
 */
public record JavaFacet(JavaCompile compile, @Nullable Path classesDirectory, List<Path> libraries) {
    public JavaFacet {
        Objects.requireNonNull(compile, "compile");
        libraries = List.copyOf(libraries);
    }
}
