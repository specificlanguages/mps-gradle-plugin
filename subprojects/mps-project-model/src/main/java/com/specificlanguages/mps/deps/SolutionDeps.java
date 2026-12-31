package com.specificlanguages.mps.deps;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/** Direct dependency and metadata facts for an MPS solution ({@code .msd}). */
public record SolutionDeps(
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
        List<BuildProjectDeps> buildProjects)
        implements ModelModuleDeps {
    public SolutionDeps {
        sources = DepsCollections.sortedDistinct(sources);
        outputs = DepsCollections.sortedDistinct(outputs);
        dependencies = DepsCollections.copyDependencies(dependencies);
        usedLanguages = DepsCollections.sortedDistinct(usedLanguages);
        importedDevKits = DepsCollections.sortedDistinct(importedDevKits);
        engagedLanguages = DepsCollections.sortedDistinct(engagedLanguages);
        buildProjects = buildProjects.stream()
                .sorted(Comparator.comparing(BuildProjectDeps::name).thenComparing(BuildProjectDeps::reference))
                .toList();
    }

    @Override
    public String kind() {
        return "solution";
    }
}
