package com.specificlanguages.mps.deps;

import java.util.List;
import java.util.Map;
import java.util.Objects;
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
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(id, "id");
        sources = ModuleDeps.sortedPaths(sources);
        outputs = ModuleDeps.sortedPaths(outputs);
        dependencies = ModuleDeps.copyDependencies(dependencies);
        usedLanguages = ModuleDeps.sortedIds(usedLanguages);
        importedDevKits = ModuleDeps.sortedIds(importedDevKits);
        engagedLanguages = ModuleDeps.sortedIds(engagedLanguages);
        extendedLanguages = ModuleDeps.sortedIds(extendedLanguages);
        runtimes = ModuleDeps.sortedIds(runtimes);
        generators = ModuleDeps.sortedIds(generators);
    }

    @Override
    public String kind() {
        return "language";
    }
}
