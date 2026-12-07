package com.specificlanguages.mps.modelparser;

import java.nio.file.Path;
import java.util.Objects;

/**
 * The tests facet of a module ({@code <facet type="tests">}).
 *
 * @param outputDirectory the directory that MPS generates tests into: {@code test_gen} next to the module descriptor.
 *     MPS keeps their generation caches in a sibling directory with the suffix {@code .caches}.
 */
public record TestsFacet(Path outputDirectory) {
    public TestsFacet {
        Objects.requireNonNull(outputDirectory, "outputDirectory");
    }
}
