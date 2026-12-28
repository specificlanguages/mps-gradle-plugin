package com.specificlanguages.mps.deps;

import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;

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
        modules = modules.stream()
                .sorted(Comparator.comparing((ModuleDeps m) -> m instanceof GeneratorDeps).thenComparing(ModuleDeps::id))
                .toList();
    }

    /** Creates a v1 {@link ModuleDepsFile}. */
    public static ModuleDepsFile v1(List<ModuleDeps> modules) {
        return new ModuleDepsFile(SCHEMA_VERSION, modules);
    }

    /** Returns the sibling {@code <descriptor>.deps.json} path for {@code descriptorFile}. */
    public static Path depsFileFor(Path descriptorFile) {
        Path fileName = descriptorFile.getFileName();
        if (fileName == null) {
            throw new IllegalArgumentException("Descriptor path has no file name: " + descriptorFile);
        }
        return descriptorFile.resolveSibling(fileName.toString() + FILE_SUFFIX);
    }
}
