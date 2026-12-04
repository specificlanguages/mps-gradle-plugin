package com.specificlanguages.mps.internal.worker;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.jar.JarFile;
import java.util.stream.Stream;

/** Sorts the contents of folders of packaged artifacts into IDEA plugins and MPS libraries. */
final class PackagedLibraries {
    private PackagedLibraries() {
    }

    /**
     * Folders and jars under {@code root} to register as libraries: everything except IDEA plugins, whose modules are
     * loaded as plugins, and files other than jars.
     */
    static List<Path> librariesOutsidePlugins(Path root) {
        List<Path> result = new ArrayList<>();
        collectLibraries(root, result);
        return result;
    }

    private static void collectLibraries(Path path, List<Path> result) {
        if (!Files.isDirectory(path)) {
            if (Files.isRegularFile(path) && path.getFileName().toString().endsWith(".jar")) result.add(path);
            return;
        }
        if (isPlugin(path)) return;
        if (!containsPlugin(path)) {
            result.add(path);
            return;
        }
        try (Stream<Path> children = Files.list(path)) {
            children.sorted().forEach(child -> collectLibraries(child, result));
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    private static boolean containsPlugin(Path dir) {
        try (Stream<Path> paths = Files.walk(dir)) {
            return paths.filter(Files::isDirectory).anyMatch(PackagedLibraries::isPlugin);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    private static boolean isPlugin(Path dir) {
        if (Files.isRegularFile(dir.resolve("META-INF/plugin.xml"))) return true;
        Path lib = dir.resolve("lib");
        if (!Files.isDirectory(lib)) return false;
        try (Stream<Path> jars = Files.list(lib)) {
            return jars.filter(p -> p.toString().endsWith(".jar")).anyMatch(PackagedLibraries::jarHasPluginDescriptor);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    private static boolean jarHasPluginDescriptor(Path jar) {
        try (JarFile file = new JarFile(jar.toFile())) {
            return file.getEntry("META-INF/plugin.xml") != null;
        } catch (IOException e) {
            return false;
        }
    }
}
