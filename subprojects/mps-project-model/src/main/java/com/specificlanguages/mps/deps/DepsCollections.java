package com.specificlanguages.mps.deps;

import java.nio.file.Path;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Internal collection-normalization helpers shared by the {@code mps-project-model} records. */
final class DepsCollections {
    private static final Comparator<Path> LEXICAL_PATH_ORDER =
            Comparator.comparing(path -> path.toString().replace('\\', '/'));

    private DepsCollections() {}

    /** Returns an unmodifiable list of the distinct elements of {@code items} in natural sorted order. */
    static <T extends Comparable<? super T>> List<T> sortedDistinct(List<T> items) {
        return items.stream().distinct().sorted().toList();
    }

    /**
     * Returns an unmodifiable list of the distinct paths of {@code items} in platform-independent lexical order
     * (case-sensitive with {@code '/'} separators, avoiding {@link Path#compareTo}).
     */
    static List<Path> sortedDistinctPaths(List<Path> items) {
        return items.stream().distinct().sorted(LEXICAL_PATH_ORDER).toList();
    }

    /** Normalizes a scope-to-dependencies map: sorted keys, sorted distinct values, and no empty lists. */
    static Map<String, List<ModuleId>> copyDependencies(Map<String, List<ModuleId>> dependencies) {
        Map<String, List<ModuleId>> copy = new TreeMap<>();
        for (Map.Entry<String, List<ModuleId>> entry : dependencies.entrySet()) {
            String scope = entry.getKey();
            if (scope.isBlank()) {
                throw new IllegalArgumentException("Dependency scope must not be blank");
            }
            List<ModuleId> ids = sortedDistinct(entry.getValue());
            if (!ids.isEmpty()) {
                copy.put(scope, ids);
            }
        }
        return Collections.unmodifiableMap(copy);
    }
}
