package com.specificlanguages.mps.deps;

import java.util.List;

/**
 * Dependencies introduced by a devkit's associated {@code <generation-plan>} model.
 *
 * @param planModules module IDs of the modules owning the generation plan model and any transitively included, forked,
 *     or contributed plan models
 * @param requiredLanguages module IDs of the languages required by the generation plan
 * @param requiredGenerators module IDs of the generators required by the generation plan
 */
public record GenerationPlanDeps(
        List<ModuleId> planModules, List<ModuleId> requiredLanguages, List<ModuleId> requiredGenerators) {
    public GenerationPlanDeps {
        planModules = DepsCollections.sortedDistinct(planModules);
        requiredLanguages = DepsCollections.sortedDistinct(requiredLanguages);
        requiredGenerators = DepsCollections.sortedDistinct(requiredGenerators);
    }
}
