package com.specificlanguages.mps.modelparser.build;

import com.specificlanguages.mps.modelparser.ModuleId;
import com.specificlanguages.mps.modelparser.MpsFileFormatException;
import com.specificlanguages.mps.modelparser.NodeReference;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/** A {@code BuildProject} root of an MPS build model, resolving listed module paths on demand. */
public final class BuildProject {
    private final NodeReference reference;
    private final String name;
    private final Path antBuildScript;
    private final List<NodeReference> dependencies;
    private final @Nullable BuildGeneratorOptions generatorOptions;
    private final @Nullable String javaLevel;
    private final boolean appliesModuleTestsPlugin;
    private final String modelFileName;
    private final Path baseDirectory;
    private final Map<String, FolderMacro> macrosById;
    private final List<UnresolvedListedModule> unresolvedListedModules;

    BuildProject(
            NodeReference reference,
            String name,
            Path antBuildScript,
            List<NodeReference> dependencies,
            @Nullable BuildGeneratorOptions generatorOptions,
            @Nullable String javaLevel,
            boolean appliesModuleTestsPlugin,
            String modelFileName,
            Path baseDirectory,
            Map<String, FolderMacro> macrosById,
            List<UnresolvedListedModule> unresolvedListedModules) {
        this.reference = Objects.requireNonNull(reference, "reference");
        this.name = Objects.requireNonNull(name, "name");
        this.antBuildScript = Objects.requireNonNull(antBuildScript, "antBuildScript");
        this.dependencies = List.copyOf(dependencies);
        this.generatorOptions = generatorOptions;
        this.javaLevel = javaLevel;
        this.appliesModuleTestsPlugin = appliesModuleTestsPlugin;
        this.modelFileName = Objects.requireNonNull(modelFileName, "modelFileName");
        this.baseDirectory = Objects.requireNonNull(baseDirectory, "baseDirectory");
        this.macrosById = Map.copyOf(macrosById);
        this.unresolvedListedModules = List.copyOf(unresolvedListedModules);
    }

    /** The node reference of this build project root in its build model. */
    public NodeReference reference() {
        return reference;
    }

    public String name() {
        return name;
    }

    /**
     * The Ant build script that the MPS build project generates: {@code fileName} (default {@code build.xml}) in
     * {@code scriptsDir}, or in {@code internalBaseDirectory} when {@code scriptsDir} is not set.
     */
    public Path antBuildScript() {
        return antBuildScript;
    }

    /** Targets of the {@code BuildProjectDependency} children of this build project, in model order. */
    public List<NodeReference> dependencies() {
        return dependencies;
    }

    /** The generator options of the project, or null if it has none. */
    public @Nullable BuildGeneratorOptions generatorOptions() {
        return generatorOptions;
    }

    /** The {@code javaLevel} of the Java options of the project, or null if not set. */
    public @Nullable String javaLevel() {
        return javaLevel;
    }

    /** Whether the project uses the module tests plugin ({@code jetbrains.mps.build.mps.tests}). */
    public boolean appliesModuleTestsPlugin() {
        return appliesModuleTestsPlugin;
    }

    /**
     * The MPS modules that the project lists, in model order, resolving folder macros from {@code macroOverrides} and
     * falling back to their default paths.
     *
     * @throws MpsFileFormatException if a folder macro has neither a value nor a default path, or refers to itself
     */
    public List<ListedModule> listedModules(Map<String, Path> macroOverrides) {
        MacroResolver resolver = new MacroResolver(macroOverrides);
        List<ListedModule> resolved = new ArrayList<>(unresolvedListedModules.size());
        for (UnresolvedListedModule module : unresolvedListedModules) {
            resolved.add(new ListedModule(
                    module.id(), module.name(), module.kind(), resolver.resolvePath(module.path()), module.generators()));
        }
        return resolved;
    }

    record FolderMacro(String name, @Nullable PathSpec defaultPath) {}

    record UnresolvedListedModule(
            ModuleId id, String name, ListedModuleKind kind, PathSpec path, List<ModuleId> generators) {}

    sealed interface PathSpec {
        record ProjectRelative(String relativePath) implements PathSpec {}

        record MacroRelative(String macroId, String relativePath) implements PathSpec {}
    }

    private final class MacroResolver {
        private final Map<String, Path> macroOverrides;
        private final Map<String, Path> resolvedMacros = new HashMap<>();
        private final Set<String> resolving = new HashSet<>();

        MacroResolver(Map<String, Path> macroOverrides) {
            this.macroOverrides = macroOverrides;
        }

        Path resolvePath(PathSpec spec) {
            Path path;
            if (spec instanceof PathSpec.ProjectRelative relative) {
                path = baseDirectory.resolve(relative.relativePath());
            } else if (spec instanceof PathSpec.MacroRelative macroRel) {
                FolderMacro macro = Objects.requireNonNull(macrosById.get(macroRel.macroId()));
                path = resolveMacro(macro).resolve(macroRel.relativePath());
            } else {
                throw new AssertionError("Unexpected PathSpec: " + spec);
            }
            return path.normalize();
        }

        private Path resolveMacro(FolderMacro macro) {
            String macroName = macro.name();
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
                throw new MpsFileFormatException(modelFileName + ": folder macro " + macroName + " of build project "
                        + name + " refers to itself");
            }
            PathSpec defaultPath = macro.defaultPath();
            if (defaultPath == null) {
                throw new MpsFileFormatException(modelFileName + ": folder macro " + macroName + " of build project "
                        + name + " has no default path and no value was given for it");
            }
            Path value = resolvePath(defaultPath);
            resolving.remove(macroName);
            resolvedMacros.put(macroName, value);
            return value;
        }
    }
}
