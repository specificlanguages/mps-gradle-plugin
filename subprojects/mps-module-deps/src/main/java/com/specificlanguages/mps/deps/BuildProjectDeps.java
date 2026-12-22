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
 * An MPS build project root extracted from a build solution's models, resolving listed module paths, build inputs, and
 * test report paths on demand.
 *
 * @param reference node reference of the {@code BuildProject} root
 * @param name build project name
 * @param antBuildScript path to the generated Ant build script, relative to the build solution directory
 * @param testBuild whether the build project applies {@code jetbrains.mps.build.mps.tests}
 * @param useMakeTask whether {@code BuildMPSPlugin.useMakeTask} is enabled
 * @param dependencies node references of build projects this one depends on
 * @param generatorOptions generator options, or {@code null} when none are declared
 * @param javaLevel Java language level, or {@code null} when not set
 * @param macros folder macros with default paths (relative to the build solution directory, or macro-relative), keyed
 *     by macro name
 * @param listedModules modules listed in the build project
 * @param buildInputs portable file and fileset inputs read by the Ant build script
 * @param testReports portable test-report output specifications from {@code BuildAspect_MpsTestModules} aspects
 * @param unknownConcepts qualified concept names encountered during extraction that were unrecognized and ignored
 */
public record BuildProjectDeps(
        NodeReference reference,
        String name,
        String antBuildScript,
        boolean testBuild,
        boolean useMakeTask,
        List<NodeReference> dependencies,
        @Nullable BuildGeneratorOptionsDeps generatorOptions,
        @Nullable String javaLevel,
        Map<String, PathSpec> macros,
        List<ListedModuleDeps> listedModules,
        List<BuildInputDeps> buildInputs,
        List<BuildTestReportDeps> testReports,
        List<String> unknownConcepts) {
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
        buildInputs = Objects.requireNonNull(buildInputs, "buildInputs").stream().distinct().sorted().toList();
        testReports = Objects.requireNonNull(testReports, "testReports").stream().distinct().sorted().toList();
        unknownConcepts =
                Objects.requireNonNull(unknownConcepts, "unknownConcepts").stream().distinct().sorted().toList();
    }

    public BuildProjectDeps(
            NodeReference reference,
            String name,
            String antBuildScript,
            boolean testBuild,
            List<NodeReference> dependencies,
            @Nullable BuildGeneratorOptionsDeps generatorOptions,
            @Nullable String javaLevel,
            Map<String, PathSpec> macros,
            List<ListedModuleDeps> listedModules) {
        this(
                reference,
                name,
                antBuildScript,
                testBuild,
                false,
                dependencies,
                generatorOptions,
                javaLevel,
                macros,
                listedModules,
                List.of(),
                List.of(),
                List.of());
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
        MacroResolver resolver = new MacroResolver(buildSolutionDirectory, macroOverrides, Set.of());
        List<ResolvedListedModule> resolved = new ArrayList<>(listedModules.size());
        for (ListedModuleDeps module : listedModules) {
            resolved.add(new ResolvedListedModule(
                    module.id(),
                    module.name(),
                    module.kind(),
                    Objects.requireNonNull(resolver.resolvePath(module.descriptor())),
                    module.generators()));
        }
        return resolved;
    }

    /**
     * Resolves {@link #buildInputs} against {@code buildSolutionDirectory} using {@code macroOverrides}, omitting any
     * inputs whose path resolves through a build project macro in {@code externallyTrackedMacros} that has neither an
     * override nor a default path.
     */
    public List<ResolvedBuildInput> resolveBuildInputs(
            Path buildSolutionDirectory, Map<String, Path> macroOverrides, Set<String> externallyTrackedMacros) {
        MacroResolver resolver = new MacroResolver(buildSolutionDirectory, macroOverrides, externallyTrackedMacros);
        List<ResolvedBuildInput> resolved = new ArrayList<>(buildInputs.size());
        for (BuildInputDeps input : buildInputs) {
            if (input instanceof BuildInputDeps.SingleFile singleFile) {
                Path path = resolver.resolvePath(singleFile.path());
                if (path != null) {
                    resolved.add(new ResolvedBuildInput.SingleFile(path));
                }
            } else if (input instanceof BuildInputDeps.Fileset fileset) {
                Path dir = resolver.resolvePath(fileset.directory());
                if (dir != null) {
                    resolved.add(new ResolvedBuildInput.Fileset(dir, fileset.includes(), fileset.excludes()));
                }
            }
        }
        return resolved;
    }

    /** Resolves the individual JUnit XML report files produced by {@link #testReports}. */
    public List<Path> resolveTestReportFiles(Path buildSolutionDirectory, Map<String, Path> macroOverrides) {
        MacroResolver resolver = new MacroResolver(buildSolutionDirectory, macroOverrides, Set.of());
        List<Path> files = new ArrayList<>();
        for (BuildTestReportDeps report : testReports) {
            Path dir = Objects.requireNonNull(resolver.resolvePath(report.reportsDir()));
            BuildTestReportDeps.OpenTestReportMode mode = report.openTestReport();
            if (mode != BuildTestReportDeps.OpenTestReportMode.OPENTEST) {
                files.add(dir.resolve("TEST-junit-jupiter-" + name + ".xml").normalize());
                files.add(dir.resolve("TEST-junit-vintage-" + name + ".xml").normalize());
            }
            if (mode != BuildTestReportDeps.OpenTestReportMode.LEGACY) {
                files.add(dir.resolve("open-test-report.xml").normalize());
            }
        }
        return files.stream().distinct().sorted().toList();
    }

    private final class MacroResolver {
        private final Path buildSolutionDirectory;
        private final Map<String, Path> macroOverrides;
        private final Set<String> externallyTrackedMacros;
        private final Map<String, Path> resolvedMacros = new HashMap<>();
        private final Set<String> skippedMacros = new HashSet<>();
        private final Set<String> resolving = new HashSet<>();

        MacroResolver(
                Path buildSolutionDirectory,
                Map<String, Path> macroOverrides,
                Set<String> externallyTrackedMacros) {
            this.buildSolutionDirectory = buildSolutionDirectory;
            this.macroOverrides = macroOverrides;
            this.externallyTrackedMacros = externallyTrackedMacros;
        }

        @Nullable Path resolvePath(PathSpec spec) {
            if (spec instanceof PathSpec.Relative relative) {
                return relative.path().isEmpty()
                        ? buildSolutionDirectory.normalize()
                        : buildSolutionDirectory.resolve(relative.path()).normalize();
            }
            if (spec instanceof PathSpec.MacroRelative macroRel) {
                Path root = resolveMacro(macroRel.macro());
                if (root == null) {
                    return null;
                }
                return macroRel.path().isEmpty()
                        ? root.normalize()
                        : root.resolve(macroRel.path()).normalize();
            }
            throw new AssertionError("Unexpected PathSpec: " + spec);
        }

        private @Nullable Path resolveMacro(String macroName) {
            if (skippedMacros.contains(macroName)) {
                return null;
            }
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
                resolving.remove(macroName);
                if (externallyTrackedMacros.contains(macroName)) {
                    skippedMacros.add(macroName);
                    return null;
                }
                throw new ModuleDepsFormatException("Folder macro '" + macroName + "' of build project '" + name
                        + "' has no default path and no value was given for it");
            }
            Path value = resolvePath(defaultPath);
            resolving.remove(macroName);
            if (value == null) {
                skippedMacros.add(macroName);
                return null;
            }
            resolvedMacros.put(macroName, value);
            return value;
        }
    }
}
