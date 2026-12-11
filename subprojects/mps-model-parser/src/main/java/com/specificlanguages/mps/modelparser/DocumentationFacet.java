package com.specificlanguages.mps.modelparser;

import java.nio.file.Path;
import org.jspecify.annotations.Nullable;

/**
 * The documentation facet of a module ({@code <facet type="documentation">}).
 *
 * @param outputDirectory the directory that MPS generates documentation into, which also holds the generation caches:
 *     the facet's {@code doc_src} with {@code ${module}} expanded, or {@code ${module}/doc_gen} for a facet without
 *     attributes and children, as MPS does. Null if {@code doc_src} uses another path variable, or if there is neither.
 */
public record DocumentationFacet(@Nullable Path outputDirectory) {}
