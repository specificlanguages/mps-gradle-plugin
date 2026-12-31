package com.specificlanguages.mps.deps;

import java.util.List;
import java.util.Map;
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
        sources = DepsCollections.sortedDistinct(sources);
        outputs = DepsCollections.sortedDistinct(outputs);
        dependencies = DepsCollections.copyDependencies(dependencies);
        usedLanguages = DepsCollections.sortedDistinct(usedLanguages);
        importedDevKits = DepsCollections.sortedDistinct(importedDevKits);
        engagedLanguages = DepsCollections.sortedDistinct(engagedLanguages);
        externalTemplateGenerators = DepsCollections.sortedDistinct(externalTemplateGenerators);
    }

    @Override
    public String kind() {
        return "generator";
    }
}
