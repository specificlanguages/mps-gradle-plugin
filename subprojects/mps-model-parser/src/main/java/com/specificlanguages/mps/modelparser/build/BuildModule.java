package com.specificlanguages.mps.modelparser.build;

import com.specificlanguages.mps.modelparser.ModuleId;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

/**
 * An MPS module that a build project builds.
 *
 * @param id the module ID, from the {@code uuid} property of the module in the build model
 * @param descriptor the module descriptor file
 * @param generators for a language, the IDs of the generators of the language in the build model
 */
public record BuildModule(ModuleId id, String name, BuildModuleKind kind, Path descriptor, List<ModuleId> generators) {
    public BuildModule {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(descriptor, "descriptor");
        generators = List.copyOf(generators);
    }
}
