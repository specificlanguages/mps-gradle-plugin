package com.specificlanguages.mps.deps;

import java.util.List;
import org.jspecify.annotations.Nullable;

/** Direct dependency and metadata facts for an MPS devkit ({@code .devkit}). */
public record DevKitDeps(
        String name,
        ModuleId id,
        List<ModuleId> exportedLanguages,
        List<ModuleId> exportedSolutions,
        List<ModuleId> extendedDevKits,
        @Nullable GenerationPlanDeps generationPlan)
        implements ModuleDeps {
    public DevKitDeps {
        exportedLanguages = DepsCollections.sortedDistinct(exportedLanguages);
        exportedSolutions = DepsCollections.sortedDistinct(exportedSolutions);
        extendedDevKits = DepsCollections.sortedDistinct(extendedDevKits);
    }

    @Override
    public String kind() {
        return "devkit";
    }
}
