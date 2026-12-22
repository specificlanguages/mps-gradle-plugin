package com.specificlanguages.mps.deps;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import org.jspecify.annotations.Nullable;

/**
 * An MPS build project root extracted from a build solution's models.
 *
 * @param reference node reference of the {@code BuildProject} root
 * @param name build project name
 * @param antBuildScript path to the generated Ant build script, relative to the build solution directory
 * @param testBuild whether the build project applies {@code jetbrains.mps.build.mps.tests}
 * @param dependencies node references of build projects this one depends on
 * @param generatorOptions generator options, or {@code null} when none are declared
 * @param javaLevel Java language level, or {@code null} when not set
 * @param macros folder macros with default paths (relative to the build solution directory, or macro-relative), keyed
 *     by macro name
 * @param listedModules modules listed in the build project
 */
public record BuildProjectDeps(
        NodeReference reference,
        String name,
        String antBuildScript,
        boolean testBuild,
        List<NodeReference> dependencies,
        @Nullable BuildGeneratorOptionsDeps generatorOptions,
        @Nullable String javaLevel,
        Map<String, PathSpec> macros,
        List<ListedModuleDeps> listedModules) {
    public BuildProjectDeps {
        Objects.requireNonNull(reference, "reference");
        Objects.requireNonNull(name, "name");
        antBuildScript = Objects.requireNonNull(antBuildScript, "antBuildScript").replace('\\', '/');
        dependencies = Objects.requireNonNull(dependencies, "dependencies").stream().distinct().sorted().toList();
        macros = Collections.unmodifiableMap(new TreeMap<>(Objects.requireNonNull(macros, "macros")));
        listedModules = Objects.requireNonNull(listedModules, "listedModules").stream()
                .sorted((a, b) -> {
                    int cmp = a.id().compareTo(b.id());
                    return cmp != 0 ? cmp : a.descriptor().compareTo(b.descriptor());
                })
                .toList();
    }

    /** Resolves the Ant build script path against {@code buildSolutionDirectory}. */
    public Path antBuildScript(Path buildSolutionDirectory) {
        return buildSolutionDirectory.resolve(antBuildScript).normalize();
    }

    /**
     * Resolves all {@link #listedModules} against {@code buildSolutionDirectory}, using {@code macroOverrides} for
     * folder macros and falling back to default paths in {@link #macros}.
     *
     * @throws ModuleDepsFormatException if a folder macro has neither a value nor a default path, or refers to itself
     */
    public List<ResolvedListedModule> resolveListedModules(
            Path buildSolutionDirectory, Map<String, Path> macroOverrides) {
        MacroResolver resolver = new MacroResolver(buildSolutionDirectory, macroOverrides);
        List<ResolvedListedModule> resolved = new ArrayList<>(listedModules.size());
        for (ListedModuleDeps module : listedModules) {
            resolved.add(new ResolvedListedModule(
                    module.id(),
                    module.name(),
                    module.kind(),
                    resolver.resolvePath(module.descriptor()),
                    module.generators()));
        }
        return resolved;
    }

    private final class MacroResolver {
        private final Path buildSolutionDirectory;
        private final Map<String, Path> macroOverrides;
        private final Map<String, Path> resolvedMacros = new HashMap<>();
        private final Set<String> resolving = new HashSet<>();

        MacroResolver(Path buildSolutionDirectory, Map<String, Path> macroOverrides) {
            this.buildSolutionDirectory = buildSolutionDirectory;
            this.macroOverrides = macroOverrides;
        }

        Path resolvePath(PathSpec spec) {
            if (spec instanceof PathSpec.Relative relative) {
                return relative.path().isEmpty()
                        ? buildSolutionDirectory.normalize()
                        : buildSolutionDirectory.resolve(relative.path()).normalize();
            }
            if (spec instanceof PathSpec.MacroRelative macroRel) {
                Path root = resolveMacro(macroRel.macro());
                return macroRel.path().isEmpty()
                        ? root.normalize()
                        : root.resolve(macroRel.path()).normalize();
            }
            throw new AssertionError("Unexpected PathSpec: " + spec);
        }

        private Path resolveMacro(String macroName) {
            Path resolved = resolvedMacros.get(macroName);
            if (resolved != null) {
                return resolved;
            }
            Path override = macroOverrides.get(macroName);
            if (override != null) {
                resolvedMacros.put(macroName, override);
                return override;
            }
            if (!resolving.add(macroName)) {
                throw new ModuleDepsFormatException(
                        "Folder macro '" + macroName + "' of build project '" + name + "' refers to itself");
            }
            PathSpec defaultPath = macros.get(macroName);
            if (defaultPath == null) {
                throw new ModuleDepsFormatException("Folder macro '" + macroName + "' of build project '" + name
                        + "' has no default path and no value was given for it");
            }
            Path value = resolvePath(defaultPath);
            resolving.remove(macroName);
            resolvedMacros.put(macroName, value);
            return value;
        }
    }
}
