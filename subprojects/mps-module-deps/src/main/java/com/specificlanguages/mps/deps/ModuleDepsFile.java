package com.specificlanguages.mps.deps;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * The contents of a {@code <descriptor>.deps.json} file: schema version and the module entries belonging to one
 * descriptor file (a language followed by its owned generators sorted by ID, or a single solution/devkit).
 */
public record ModuleDepsFile(int schemaVersion, List<ModuleDeps> modules) {
    /** The current supported schema version. */
    public static final int SCHEMA_VERSION = 1;

    /** Suffix appended to a module descriptor file name ({@code .mpl}, {@code .msd}, {@code .devkit}). */
    public static final String FILE_SUFFIX = ".deps.json";

    public ModuleDepsFile {
        if (schemaVersion != SCHEMA_VERSION) {
            throw new ModuleDepsFormatException(
                    "Unsupported module deps schemaVersion " + schemaVersion + " (expected " + SCHEMA_VERSION + ").");
        }
        Objects.requireNonNull(modules, "modules");
        List<ModuleDeps> primary = new ArrayList<>();
        List<GeneratorDeps> generators = new ArrayList<>();
        for (ModuleDeps module : modules) {
            if (module instanceof GeneratorDeps g) {
                generators.add(g);
            } else {
                primary.add(module);
            }
        }
        primary.sort(Comparator.comparing(ModuleDeps::id));
        generators.sort(Comparator.comparing(GeneratorDeps::id));
        List<ModuleDeps> ordered = new ArrayList<>(primary.size() + generators.size());
        ordered.addAll(primary);
        ordered.addAll(generators);
        modules = List.copyOf(ordered);
    }

    /** Creates a v1 {@link ModuleDepsFile}. */
    public static ModuleDepsFile v1(List<ModuleDeps> modules) {
        return new ModuleDepsFile(SCHEMA_VERSION, modules);
    }

    /** Returns the sibling {@code <descriptor>.deps.json} path for {@code descriptorFile}. */
    public static Path depsFileFor(Path descriptorFile) {
        Objects.requireNonNull(descriptorFile, "descriptorFile");
        Path fileName = descriptorFile.getFileName();
        if (fileName == null) {
            throw new IllegalArgumentException("Descriptor path has no file name: " + descriptorFile);
        }
        return descriptorFile.resolveSibling(fileName.toString() + FILE_SUFFIX);
    }
}
