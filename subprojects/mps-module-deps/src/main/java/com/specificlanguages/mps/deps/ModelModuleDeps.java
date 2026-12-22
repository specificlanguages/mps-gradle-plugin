package com.specificlanguages.mps.deps;

import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/** A {@link ModuleDeps} for a module that holds models: a solution, a language, or a generator. */
public sealed interface ModelModuleDeps extends ModuleDeps permits SolutionDeps, LanguageDeps, GeneratorDeps {
    /** Whether a make task generates and compiles this module (not externally compiled, and has a generation target). */
    boolean made();

    /** Portable paths of model roots and Java libraries. */
    List<PathSpec> sources();

    /**
     * Portable path of the primary output root ({@code generatorOutputPath}, e.g. {@code source_gen} or
     * {@code generator/source_gen}), or {@code null} if none. Used to resolve configured extra output directories
     * relative to its parent.
     */
    @Nullable PathSpec outputRoot();

    /** Portable paths of all standard and facet output directories MPS writes for this module (including caches). */
    List<PathSpec> outputs();

    /** Declared module dependencies grouped by scope. */
    Map<String, List<ModuleId>> dependencies();

    /** Declared dependencies of the given {@code scope}, or an empty list if none. */
    default List<ModuleId> dependencies(String scope) {
        return dependencies().getOrDefault(scope, List.of());
    }

    /** All declared dependency module IDs across all scopes, deduplicated and sorted. */
    default List<ModuleId> allDependencies() {
        return dependencies().values().stream().flatMap(List::stream).distinct().sorted().toList();
    }

    /** Languages directly imported by the module's models. */
    List<ModuleId> usedLanguages();

    /** Devkits directly imported by the module's models. */
    List<ModuleId> importedDevKits();

    /** Languages engaged on generation by the module's models. */
    List<ModuleId> engagedLanguages();
}
