package com.specificlanguages.mps.deps;

import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

/**
 * A module listed in an MPS build project with its descriptor path resolved on disk.
 *
 * @param id module ID
 * @param name module name
 * @param kind module kind
 * @param descriptor resolved path to the module descriptor
 * @param generators module IDs of the language's owned generators
 */
public record ResolvedListedModule(
        ModuleId id, String name, ListedModuleKind kind, Path descriptor, List<ModuleId> generators) {
    public ResolvedListedModule {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(descriptor, "descriptor");
        generators = List.copyOf(Objects.requireNonNull(generators, "generators"));
    }
}
