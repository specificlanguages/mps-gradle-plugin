package com.specificlanguages.mps.modelparser.build;

import java.nio.file.Path;
import java.util.Objects;

/**
 * An MPS module that a build project builds.
 *
 * @param descriptor the module descriptor file
 */
public record BuildModule(String name, BuildModuleKind kind, Path descriptor) {
    public BuildModule {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(descriptor, "descriptor");
    }
}
