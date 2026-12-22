package com.specificlanguages.mps.deps;

import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

/**
 * A resolved input file or directory fileset read by an Ant build script, produced by
 * {@link BuildProjectDeps#resolveBuildInputs}.
 */
public sealed interface ResolvedBuildInput {
    /** A single input file at {@code path}. */
    record SingleFile(Path path) implements ResolvedBuildInput {
        public SingleFile {
            Objects.requireNonNull(path, "path");
        }
    }

    /** A directory fileset rooted at {@code directory} with optional Ant-style {@code includes} and {@code excludes}. */
    record Fileset(Path directory, List<String> includes, List<String> excludes) implements ResolvedBuildInput {
        public Fileset {
            Objects.requireNonNull(directory, "directory");
            includes = List.copyOf(Objects.requireNonNull(includes, "includes"));
            excludes = List.copyOf(Objects.requireNonNull(excludes, "excludes"));
        }
    }
}
