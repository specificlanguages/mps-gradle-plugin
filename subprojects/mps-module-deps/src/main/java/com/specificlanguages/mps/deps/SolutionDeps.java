package com.specificlanguages.mps.deps;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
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
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(id, "id");
        sources = ModuleDeps.sortedPaths(sources);
        outputs = ModuleDeps.sortedPaths(outputs);
        dependencies = ModuleDeps.copyDependencies(dependencies);
        usedLanguages = ModuleDeps.sortedIds(usedLanguages);
        importedDevKits = ModuleDeps.sortedIds(importedDevKits);
        engagedLanguages = ModuleDeps.sortedIds(engagedLanguages);
        buildProjects = Objects.requireNonNull(buildProjects, "buildProjects").stream()
                .sorted(Comparator.comparing(BuildProjectDeps::name).thenComparing(BuildProjectDeps::reference))
                .toList();
    }

    @Override
    public String kind() {
        return "solution";
    }
}
