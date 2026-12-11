package com.specificlanguages.mps.modelparser;

import java.nio.file.Path;
import org.jspecify.annotations.Nullable;

/**
 * The plain text facet of a module ({@code <facet type="plaintext">}), which lets MPS generate text files.
 *
 * @param outputDirectory the directory that MPS generates into: the facet's {@code root} with {@code ${module}}
 *     expanded or, without a {@code root}, the output root of the module. Null if {@code root} uses another path
 *     variable, or if there is neither. MPS keeps generation caches in a sibling directory with the suffix
 *     {@code .caches}.
 */
public record PlainTextFacet(@Nullable Path outputDirectory) {}
