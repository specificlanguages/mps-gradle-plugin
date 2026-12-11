package com.specificlanguages.mps.modelparser.build;

import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

/**
 * An MPS module that a build project builds.
 *
 * @param id the module ID, as the build model lists it
 * @param descriptor the module descriptor file
 * @param generators for a language, the IDs of its generators that the build model lists
 */
public record BuildModule(String id, String name, BuildModuleKind kind, Path descriptor, List<String> generators) {
    public BuildModule {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(descriptor, "descriptor");
        generators = List.copyOf(generators);
    }
}
