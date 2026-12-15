package com.specificlanguages.mps.modelparser;

import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

/**
 * The descriptor of an MPS devkit ({@code .devkit}).
 *
 * @param name the name of the devkit
 * @param id the module ID
 * @param file the {@code .devkit} descriptor file
 * @param exportedLanguages module IDs of the languages that the devkit exports
 * @param exportedSolutions module IDs of the solutions that the devkit exports
 * @param extendedDevKits module IDs of the devkits that the devkit extends
 */
public record DevKit(
        String name,
        ModuleId id,
        Path file,
        List<ModuleId> exportedLanguages,
        List<ModuleId> exportedSolutions,
        List<ModuleId> extendedDevKits)
        implements ModuleDescriptor {

    public DevKit {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(file, "file");
        exportedLanguages = List.copyOf(exportedLanguages);
        exportedSolutions = List.copyOf(exportedSolutions);
        extendedDevKits = List.copyOf(extendedDevKits);
    }
}
