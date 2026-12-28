package com.specificlanguages.mps.deps;

import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/** Direct dependency and metadata facts for an MPS language ({@code .mpl}). */
public record LanguageDeps(
        String name,
        ModuleId id,
        boolean made,
        List<PathSpec> sources,
        @Nullable PathSpec outputRoot,
        List<PathSpec> outputs,
        Map<String, List<ModuleId>> dependencies,
        List<ModuleId> usedLanguages,
        List<ModuleId> importedDevKits,
        List<ModuleId> engagedLanguages,
        List<ModuleId> extendedLanguages,
        List<ModuleId> runtimes,
        List<ModuleId> generators)
        implements ModelModuleDeps {
    public LanguageDeps {
        sources = DepsCollections.sortedDistinct(sources);
        outputs = DepsCollections.sortedDistinct(outputs);
        dependencies = DepsCollections.copyDependencies(dependencies);
        usedLanguages = DepsCollections.sortedDistinct(usedLanguages);
        importedDevKits = DepsCollections.sortedDistinct(importedDevKits);
        engagedLanguages = DepsCollections.sortedDistinct(engagedLanguages);
        extendedLanguages = DepsCollections.sortedDistinct(extendedLanguages);
        runtimes = DepsCollections.sortedDistinct(runtimes);
        generators = DepsCollections.sortedDistinct(generators);
    }

    @Override
    public String kind() {
        return "language";
    }
}
