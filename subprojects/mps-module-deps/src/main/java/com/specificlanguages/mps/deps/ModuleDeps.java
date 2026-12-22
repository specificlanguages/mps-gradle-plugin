package com.specificlanguages.mps.deps;

import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import org.jspecify.annotations.Nullable;

/**
 * Direct dependency and metadata facts for one MPS module, stored in a {@code <descriptor>.deps.json} file.
 *
 * <p>All paths stored inside a {@link ModuleDeps} are portable {@link PathSpec}s relative to the module descriptor's
 * directory (or anchored at a path variable).
 */
public sealed interface ModuleDeps permits ModelModuleDeps, DevKitDeps {
    /** Dependency scope when MPS uses its default ({@code SDependencyScope.DEFAULT}) scope. */
    String SCOPE_DEFAULT = "default";

    /** Dependency scope for design-time dependencies ({@code SDependencyScope.DESIGN}). */
    String SCOPE_DESIGN = "design";

    /** Dependency scope for generation-target languages ({@code SDependencyScope.GENERATES_INTO}). */
    String SCOPE_GENERATE_INTO = "generate-into";

    /** Dependency scope for extended languages/generators ({@code SDependencyScope.EXTENDS}). */
    String SCOPE_EXTEND = "extend";

    /** The module name (namespace for languages and generators). */
    String name();

    /** The module ID. */
    ModuleId id();

    /** Returns {@code "solution"}, {@code "language"}, {@code "generator"}, or {@code "devkit"}. */
    String kind();

    /** Canonical helper to sort and deduplicate module ID lists. */
    static List<ModuleId> sortedIds(List<ModuleId> ids) {
        return Objects.requireNonNull(ids, "ids").stream().distinct().sorted().toList();
    }

    /** Canonical helper to sort and deduplicate path specs. */
    static List<PathSpec> sortedPaths(List<PathSpec> paths) {
        return Objects.requireNonNull(paths, "paths").stream().distinct().sorted().toList();
    }

    /** Canonical helper to normalize scope-to-dependencies maps (sorted keys, sorted distinct values, no empty lists). */
    static Map<String, List<ModuleId>> copyDependencies(Map<String, List<ModuleId>> dependencies) {
        Objects.requireNonNull(dependencies, "dependencies");
        Map<String, List<ModuleId>> copy = new TreeMap<>();
        for (Map.Entry<String, List<ModuleId>> entry : dependencies.entrySet()) {
            String scope = Objects.requireNonNull(entry.getKey(), "dependency scope");
            if (scope.isBlank()) {
                throw new IllegalArgumentException("Dependency scope must not be blank");
            }
            List<ModuleId> ids = sortedIds(entry.getValue());
            if (!ids.isEmpty()) {
                copy.put(scope, ids);
            }
        }
        return Collections.unmodifiableMap(copy);
    }

    /** Resolves a list of portable {@link PathSpec}s against {@code moduleDirectory} and {@code pathVariables}. */
    static List<Path> resolvePaths(List<PathSpec> specs, Path moduleDirectory, Map<String, Path> pathVariables) {
        return specs.stream()
                .map(spec -> spec.resolveOrNull(moduleDirectory, pathVariables))
                .filter(Objects::nonNull)
                .distinct()
                .toList();
    }

    /** Resolves a nullable {@link PathSpec} against {@code moduleDirectory} and {@code pathVariables}. */
    static @Nullable Path resolvePathOrNull(
            @Nullable PathSpec spec, Path moduleDirectory, Map<String, Path> pathVariables) {
        return spec == null ? null : spec.resolveOrNull(moduleDirectory, pathVariables);
    }
}
