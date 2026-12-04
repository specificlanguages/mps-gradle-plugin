package com.specificlanguages.mps.modelparser.build;

import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * A {@code BuildProject} root of an MPS build model.
 *
 * @param buildFile the build script that the project generates: {@code internalBaseDirectory}/{@code fileName}
 * @param modules the MPS modules that the project builds, in model order
 * @param generatorOptions the generator options of the project, if it has any
 * @param javaLevel the {@code javaLevel} of the Java options of the project, if set
 * @param appliesModuleTestsPlugin whether the project uses the module tests plugin
 *     ({@code jetbrains.mps.build.mps.tests})
 * @param folderMacros the folder macros that module paths use, resolved to directories
 */
public record BuildProject(
        String name,
        Path buildFile,
        List<BuildModule> modules,
        Optional<BuildGeneratorOptions> generatorOptions,
        Optional<String> javaLevel,
        boolean appliesModuleTestsPlugin,
        Map<String, Path> folderMacros) {

    public BuildProject {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(buildFile, "buildFile");
        Objects.requireNonNull(generatorOptions, "generatorOptions");
        Objects.requireNonNull(javaLevel, "javaLevel");
        modules = List.copyOf(modules);
        folderMacros = Collections.unmodifiableMap(new LinkedHashMap<>(folderMacros));
    }
}
