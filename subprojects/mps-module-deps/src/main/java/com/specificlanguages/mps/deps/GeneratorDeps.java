package com.specificlanguages.mps.deps;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/** Direct dependency and metadata facts for an MPS generator (owned by a language's {@code .mpl}). */
public record GeneratorDeps(
        String name,
        ModuleId id,
        ModuleId sourceLanguage,
        boolean made,
        List<PathSpec> sources,
        @Nullable PathSpec outputRoot,
        List<PathSpec> outputs,
        Map<String, List<ModuleId>> dependencies,
        List<ModuleId> usedLanguages,
        List<ModuleId> importedDevKits,
        List<ModuleId> engagedLanguages,
        List<ModuleId> externalTemplateGenerators)
        implements ModelModuleDeps {
    public GeneratorDeps {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(sourceLanguage, "sourceLanguage");
        sources = ModuleDeps.sortedPaths(sources);
        outputs = ModuleDeps.sortedPaths(outputs);
        dependencies = ModuleDeps.copyDependencies(dependencies);
        usedLanguages = ModuleDeps.sortedIds(usedLanguages);
        importedDevKits = ModuleDeps.sortedIds(importedDevKits);
        engagedLanguages = ModuleDeps.sortedIds(engagedLanguages);
        externalTemplateGenerators = ModuleDeps.sortedIds(externalTemplateGenerators);
    }

    @Override
    public String kind() {
        return "generator";
    }
}
