package com.specificlanguages.mps.modelparser;

import java.nio.file.Path;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * The Java facet of a module ({@code <facet type="java">}): how MPS compiles the module and which classes it adds.
 *
 * @param classesDirectory the path of the first {@code classes} entry marked {@code generated="true"}, with
 *     {@code ${module}} expanded, or {@code ${module}/classes_gen} for a facet without attributes and children, as MPS
 *     does; null if there is neither
 */
public record JavaFacet(JavaCompile compile, @Nullable Path classesDirectory) {
    public JavaFacet {
        Objects.requireNonNull(compile, "compile");
    }
}
