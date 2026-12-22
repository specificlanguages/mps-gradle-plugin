package com.specificlanguages.mps.deps;

import java.nio.file.Path;
import java.util.Map;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * A portable path recorded in a {@code .deps.json} file: either relative to a base directory (the module directory or
 * build solution directory), or anchored at a named path variable / folder macro.
 */
public sealed interface PathSpec extends Comparable<PathSpec> {
    /**
     * Resolves this path against {@code baseDirectory} using {@code pathVariables}. Returns {@code null} if this path
     * uses a macro not present in {@code pathVariables}.
     */
    @Nullable Path resolveOrNull(Path baseDirectory, Map<String, Path> pathVariables);

    /** Returns a new {@link PathSpec} obtained by resolving {@code subpath} against this path. */
    PathSpec resolve(String subpath);

    /** A path relative to the owning base directory (using {@code /} separators). */
    record Relative(String path) implements PathSpec {
        public Relative {
            Objects.requireNonNull(path, "path");
            path = normalizeSeparators(path);
        }

        @Override
        public Path resolveOrNull(Path baseDirectory, Map<String, Path> pathVariables) {
            return path.isEmpty() ? baseDirectory.normalize() : baseDirectory.resolve(path).normalize();
        }

        @Override
        public PathSpec resolve(String subpath) {
            Objects.requireNonNull(subpath, "subpath");
            return subpath.isEmpty() ? this : new Relative(joinNormalized(path, subpath));
        }

        @Override
        public int compareTo(PathSpec other) {
            if (other instanceof Relative r) {
                return path.compareTo(r.path);
            }
            return -1;
        }
    }

    /** A path anchored at a named path variable / folder macro. */
    record MacroRelative(String macro, String path) implements PathSpec {
        public MacroRelative {
            Objects.requireNonNull(macro, "macro");
            Objects.requireNonNull(path, "path");
            if (macro.isBlank()) {
                throw new IllegalArgumentException("Macro name must not be blank");
            }
            path = normalizeSeparators(path);
        }

        @Override
        public @Nullable Path resolveOrNull(Path baseDirectory, Map<String, Path> pathVariables) {
            Path root = pathVariables.get(macro);
            if (root == null) {
                return null;
            }
            return path.isEmpty() ? root.normalize() : root.resolve(path).normalize();
        }

        @Override
        public PathSpec resolve(String subpath) {
            Objects.requireNonNull(subpath, "subpath");
            return subpath.isEmpty() ? this : new MacroRelative(macro, joinNormalized(path, subpath));
        }

        @Override
        public int compareTo(PathSpec other) {
            if (other instanceof MacroRelative m) {
                int cmp = macro.compareTo(m.macro);
                return cmp != 0 ? cmp : path.compareTo(m.path);
            }
            return 1;
        }
    }

    /** Normalizes {@code path} to forward-slash separators, mapping {@code "."} to {@code ""}. */
    public static String normalizeRelative(Path path) {
        String normalized = normalizeSeparators(path.normalize().toString());
        return ".".equals(normalized) ? "" : normalized;
    }

    private static String normalizeSeparators(String raw) {
        return raw.replace('\\', '/');
    }

    private static String joinNormalized(String base, String subpath) {
        String cleanSubpath = normalizeSeparators(subpath);
        Path combined = base.isEmpty() ? Path.of(cleanSubpath) : Path.of(base).resolve(cleanSubpath);
        return normalizeRelative(combined);
    }
}
