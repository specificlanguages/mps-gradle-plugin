package com.specificlanguages.mps.modelparser.build;

import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * A {@code BuildProject} root of an MPS build model.
 *
 * @param antBuildScript the Ant build script that the MPS build project generates: {@code fileName} (default
 *     {@code build.xml}) in {@code scriptsDir}, or in {@code internalBaseDirectory} when {@code scriptsDir} is not
 *     set
 * @param listedModules the MPS modules that the project lists, in model order
 * @param generatorOptions the generator options of the project, or null if it has none
 * @param javaLevel the {@code javaLevel} of the Java options of the project, or null if not set
 * @param appliesModuleTestsPlugin whether the project uses the module tests plugin
 *     ({@code jetbrains.mps.build.mps.tests})
 * @param folderMacros the folder macros that module and scripts directory paths use, resolved to directories
 */
public record BuildProject(
        String name,
        Path antBuildScript,
        List<ListedModule> listedModules,
        @Nullable BuildGeneratorOptions generatorOptions,
        @Nullable String javaLevel,
        boolean appliesModuleTestsPlugin,
        Map<String, Path> folderMacros) {

    public BuildProject {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(antBuildScript, "antBuildScript");
        listedModules = List.copyOf(listedModules);
        folderMacros = Collections.unmodifiableMap(new LinkedHashMap<>(folderMacros));
    }
}
