package com.specificlanguages.mps.deps;

import java.nio.file.Path;
import java.util.List;

/**
 * A resolved input file or directory fileset read by an Ant build script, produced by
 * {@link BuildProjectDeps#resolveBuildInputs}.
 */
public sealed interface ResolvedBuildInput {
    /** A single input file at {@code path}. */
    record SingleFile(Path path) implements ResolvedBuildInput {}

    /** A directory fileset rooted at {@code directory} with optional Ant-style {@code includes} and {@code excludes}. */
    record Fileset(Path directory, List<String> includes, List<String> excludes) implements ResolvedBuildInput {
        public Fileset {
            includes = List.copyOf(includes);
            excludes = List.copyOf(excludes);
        }
    }
}
