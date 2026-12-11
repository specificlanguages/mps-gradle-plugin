package com.specificlanguages.mps.internal.worker.protocol;

import java.io.Serializable;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * A make request: the modules that MPS in the make worker loads, the modules and generators among them that it makes,
 * and how.
 *
 * @param descriptors descriptor files of the modules that MPS loads as source modules, with their generators
 * @param moduleIds IDs of the modules and generators to make, among those that MPS loads
 * @param generatorOptions the generator options to make the modules with
 * @param javaLevel the Java language level to compile for, or {@code null} for the default of MPS
 */
public record MakeRequest(
        List<String> descriptors, List<String> moduleIds, GeneratorOptions generatorOptions,
        @Nullable String javaLevel)
        implements Serializable {
    public MakeRequest {
        descriptors = List.copyOf(descriptors);
        moduleIds = List.copyOf(moduleIds);
        Objects.requireNonNull(generatorOptions, "generatorOptions");
    }
}
