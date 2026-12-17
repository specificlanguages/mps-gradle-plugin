package com.specificlanguages.mps.modelparser.build;

import com.specificlanguages.mps.modelparser.ModuleId;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

/**
 * An MPS module listed by a build project.
 *
 * @param id the module ID, from the {@code uuid} property of the module in the build model
 * @param descriptor the module descriptor file
 * @param generators for a language, the IDs of the generators of the language in the build model
 */
public record ListedModule(
        ModuleId id, String name, ListedModuleKind kind, Path descriptor, List<ModuleId> generators) {
    public ListedModule {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(descriptor, "descriptor");
        generators = List.copyOf(generators);
    }
}
