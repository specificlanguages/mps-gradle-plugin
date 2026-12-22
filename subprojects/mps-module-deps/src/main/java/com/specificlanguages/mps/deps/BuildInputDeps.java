package com.specificlanguages.mps.deps;

import java.util.List;
import java.util.Objects;

/**
 * A portable build-input entry recorded in a {@link BuildProjectDeps}: either a single file or a directory fileset with
 * optional Ant-style include and exclude patterns.
 */
public sealed interface BuildInputDeps extends Comparable<BuildInputDeps> {
    /** A single input file at {@code path}. */
    record SingleFile(PathSpec path) implements BuildInputDeps {
        public SingleFile {
            Objects.requireNonNull(path, "path");
        }

        @Override
        public int compareTo(BuildInputDeps other) {
            if (other instanceof SingleFile s) {
                return path.compareTo(s.path);
            }
            return -1;
        }
    }

    /** A directory fileset rooted at {@code directory} with optional Ant-style {@code includes} and {@code excludes}. */
    record Fileset(PathSpec directory, List<String> includes, List<String> excludes) implements BuildInputDeps {
        public Fileset {
            Objects.requireNonNull(directory, "directory");
            includes = Objects.requireNonNull(includes, "includes").stream()
                    .distinct()
                    .sorted()
                    .toList();
            excludes = Objects.requireNonNull(excludes, "excludes").stream()
                    .distinct()
                    .sorted()
                    .toList();
        }

        @Override
        public int compareTo(BuildInputDeps other) {
            if (other instanceof Fileset f) {
                int cmp = directory.compareTo(f.directory);
                if (cmp != 0) {
                    return cmp;
                }
                cmp = compareStringLists(includes, f.includes);
                return cmp != 0 ? cmp : compareStringLists(excludes, f.excludes);
            }
            return 1;
        }
    }

    private static int compareStringLists(List<String> a, List<String> b) {
        int min = Math.min(a.size(), b.size());
        for (int i = 0; i < min; i++) {
            int cmp = a.get(i).compareTo(b.get(i));
            if (cmp != 0) {
                return cmp;
            }
        }
        return Integer.compare(a.size(), b.size());
    }
}
