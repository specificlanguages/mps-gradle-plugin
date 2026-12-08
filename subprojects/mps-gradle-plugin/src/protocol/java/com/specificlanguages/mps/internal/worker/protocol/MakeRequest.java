package com.specificlanguages.mps.internal.worker.protocol;

import java.io.Serializable;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * A make request: the modules that MPS in the make worker is to make, and how.
 *
 * @param modules descriptor files of the modules to make
 * @param dependencies descriptor files of modules that MPS loads as source modules, but doesn't make
 * @param generatorOptions the generator options to make the modules with
 * @param javaLevel the Java language level to compile for, or {@code null} for the default of MPS
 */
public record MakeRequest(
        List<String> modules, List<String> dependencies, GeneratorOptions generatorOptions,
        @Nullable String javaLevel)
        implements Serializable {
    public MakeRequest {
        modules = List.copyOf(modules);
        dependencies = List.copyOf(dependencies);
        Objects.requireNonNull(generatorOptions, "generatorOptions");
    }
}
