package com.specificlanguages.mps.internal.worker;

import com.specificlanguages.mps.internal.worker.protocol.WorkerIdentity;
import de.itemis.mps.gradle.logging.IdeaLogKt;
import de.itemis.mps.gradle.project.loader.EnvironmentKind;
import de.itemis.mps.gradle.project.loader.Macro;
import de.itemis.mps.gradle.project.loader.ProjectLoader;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.function.Consumer;
import kotlin.Unit;
import org.jspecify.annotations.Nullable;

/** Shared {@link ProjectLoader} and log-file helpers for MPS workers. */
final class WorkerEnvironment {
    private WorkerEnvironment() {}

    static String ideaLogFile() {
        return IdeaLogKt.ideaLogFile().getPath();
    }

    /** Builds a {@link ProjectLoader} for the make worker, scanning {@code identity.artifactRoots()} for plugins. */
    static ProjectLoader forMakeWorker(WorkerIdentity identity) {
        return buildLoader(identity, builder -> {
            var envConfig = builder.getEnvironmentConfigBuilder();
            for (String root : identity.artifactRoots()) {
                envConfig.addPluginsRecursivelyFrom(Path.of(root));
            }
        });
    }

    /**
     * Builds a {@link ProjectLoader} for the module-deps worker, registering existing {@code projectLibraryPaths} and
     * {@code identity.artifactRoots()} in {@code EnvironmentConfigBuilder.libraries} and scanning artifact roots for
     * packaged plugins.
     */
    static ProjectLoader forModuleDepsWorker(WorkerIdentity identity, Collection<Path> projectLibraryPaths) {
        return buildLoader(identity, builder -> {
            var envConfig = builder.getEnvironmentConfigBuilder();
            Set<Path> addedLibraries = new LinkedHashSet<>();
            for (Path libPath : projectLibraryPaths) {
                addExistingLibrary(libPath, addedLibraries, envConfig.getLibraries());
            }
            for (String root : identity.artifactRoots()) {
                Path canonical = addExistingLibrary(Path.of(root), addedLibraries, envConfig.getLibraries());
                if (canonical != null) {
                    // Always scan artifact roots for packaged MPS plugins even if the same directory also appears in
                    // .mps/libraries.xml.
                    envConfig.addPluginsRecursivelyFrom(canonical);
                }
            }
        });
    }

    private static ProjectLoader buildLoader(WorkerIdentity identity, Consumer<ProjectLoader.Builder> configure) {
        Path mpsHome = Path.of(identity.mpsHome());
        return ProjectLoader.Companion.build(builder -> {
            builder.setEnvironmentKind(EnvironmentKind.MPS);
            // Writes MPS's log to idea.log instead of to the console.
            builder.setVerbose(false);
            var envConfig = builder.getEnvironmentConfigBuilder();
            envConfig.addPluginsRecursivelyFrom(mpsHome.resolve("plugins"));
            configure.accept(builder);
            identity.pathVariables().forEach((name, value) -> envConfig.getMacros().add(new Macro(name, value)));
            return Unit.INSTANCE;
        });
    }

    private static @Nullable Path addExistingLibrary(
            Path path, Set<Path> addedLibraries, Collection<String> targetLibraries) {
        if (!Files.exists(path)) {
            return null;
        }
        Path canonical = canonicalOrNormalized(path);
        if (addedLibraries.add(canonical)) {
            targetLibraries.add(canonical.toString());
        }
        return canonical;
    }

    private static Path canonicalOrNormalized(Path path) {
        Path abs = path.toAbsolutePath().normalize();
        try {
            return abs.toRealPath();
        } catch (IOException ignored) {
            return abs;
        }
    }
}
