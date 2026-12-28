package com.specificlanguages.mps.deps;

import java.util.List;

/**
 * An unresolved module listed in an MPS build project, with its portable descriptor {@link PathSpec}.
 *
 * @param id module ID
 * @param name module name
 * @param kind module kind
 * @param descriptor portable path to the module descriptor (relative to the build solution directory, or macro-relative)
 * @param generators module IDs of the language's owned generators listed in the build project
 */
public record ListedModuleDeps(
        ModuleId id, String name, ListedModuleKind kind, PathSpec descriptor, List<ModuleId> generators) {
    public ListedModuleDeps {
        generators = DepsCollections.sortedDistinct(generators);
    }
}
