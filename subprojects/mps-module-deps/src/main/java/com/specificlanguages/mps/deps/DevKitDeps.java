package com.specificlanguages.mps.deps;

import java.util.List;
import java.util.Objects;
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
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(id, "id");
        exportedLanguages = ModuleDeps.sortedIds(exportedLanguages);
        exportedSolutions = ModuleDeps.sortedIds(exportedSolutions);
        extendedDevKits = ModuleDeps.sortedIds(extendedDevKits);
    }

    @Override
    public String kind() {
        return "devkit";
    }
}
