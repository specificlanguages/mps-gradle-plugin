package com.specificlanguages.mps.deps.xml;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import org.jspecify.annotations.Nullable;

/**
 * Streams default model root directories and MPS build projects from an MPS {@code <solution>} descriptor and its XML
 * build models (single-file {@code .mps} and file-per-root {@code .model} + {@code *.mpsr}).
 */
public final class BuildSolutionXml {
    private static final String MODULE_PATH_VARIABLE = "${module}";
    /** The default model root type; MPS's {@code PersistenceRegistry.DEFAULT_MODEL_ROOT}. */
    private static final String DEFAULT_MODEL_ROOT = "default";

    private BuildSolutionXml() {}

    /** Reads all MPS build projects in the default model roots of the build solution at {@code descriptorFile}. */
    public static List<XmlBuildProject> readBuildProjects(Path descriptorFile) {
        return readBuildProjects(descriptorFile, Files::newInputStream);
    }

    /**
     * Reads all MPS build projects in the default model roots of the build solution at {@code descriptorFile}, opening
     * the descriptor and every model file through {@code opener}.
     *
     * @throws MpsFileFormatException if the descriptor cannot be read, is not a {@code <solution>}, contains a binary
     *     {@code .mpb} model, or contains malformed / unsupported XML
     */
    public static List<XmlBuildProject> readBuildProjects(Path descriptorFile, BuildModelXmlParser.FileOpener opener) {
        List<Path> modelRoots;
        try (InputStream content = opener.open(descriptorFile)) {
            if (content == null) {
                throw new MpsFileFormatException("Build solution descriptor " + descriptorFile + " could not be read.");
            }
            modelRoots = defaultModelRootDirectories(descriptorFile, content);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read " + descriptorFile, e);
        }

        Path solutionDir = moduleDirectoryOf(descriptorFile);
        Set<Path> discoveredModels = new LinkedHashSet<>();
        for (Path modelRoot : modelRoots) {
            collectModelFiles(modelRoot, discoveredModels);
        }

        List<XmlBuildProject> projects = new ArrayList<>();
        for (Path modelFile : discoveredModels) {
            projects.addAll(BuildModelXmlParser.parse(modelFile, solutionDir, opener));
        }
        return List.copyOf(projects);
    }

    /** Reads the {@code default} model root directories of the solution descriptor at {@code descriptorFile}. */
    public static List<Path> defaultModelRootDirectories(Path descriptorFile) {
        try (InputStream content = Files.newInputStream(descriptorFile)) {
            return defaultModelRootDirectories(descriptorFile, content);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read " + descriptorFile, e);
        }
    }

    /** Reads the {@code default} model root directories from {@code content}, the XML bytes of {@code descriptorFile}. */
    public static List<Path> defaultModelRootDirectories(Path descriptorFile, byte[] content) {
        return defaultModelRootDirectories(descriptorFile, new ByteArrayInputStream(content));
    }

    /**
     * Streams the {@code default} model root directories from {@code content}, the XML stream of
     * {@code descriptorFile}. Paths referencing path variables other than {@code ${module}} and non-default model roots
     * are ignored.
     *
     * @throws MpsFileFormatException if the stream is not well-formed XML or its root element is not {@code <solution>}
     */
    public static List<Path> defaultModelRootDirectories(Path descriptorFile, InputStream content) {
        Path moduleDirectory = moduleDirectoryOf(descriptorFile);
        String fileName = descriptorFile.toString();
        try {
            XMLStreamReader reader = StaxXml.openReader(content, fileName);
            try {
                String rootTag = StaxXml.moveToRootElement(reader, fileName);
                if (!"solution".equals(rootTag)) {
                    throw new MpsFileFormatException(
                            descriptorFile + " is not a solution descriptor (root element <" + rootTag + ">)");
                }
                List<Path> result = new ArrayList<>();
                String tag;
                while ((tag = StaxXml.nextChildElement(reader)) != null) {
                    if ("models".equals(tag)) {
                        readModelsElement(reader, moduleDirectory, result);
                    } else {
                        StaxXml.skipElement(reader);
                    }
                }
                return List.copyOf(result);
            } finally {
                reader.close();
            }
        } catch (XMLStreamException e) {
            throw new MpsFileFormatException(fileName + " is not well-formed XML: " + e.getMessage(), e);
        }
    }

    private static Path moduleDirectoryOf(Path descriptorFile) {
        Path parent = descriptorFile.getParent();
        Path moduleDirectory = parent != null ? parent : descriptorFile.toAbsolutePath().getParent();
        if (moduleDirectory == null) {
            throw new MpsFileFormatException(descriptorFile + " has no parent directory");
        }
        return moduleDirectory;
    }

    private static void collectModelFiles(Path directory, Set<Path> result) {
        if (!Files.isDirectory(directory)) {
            return;
        }
        Path header = directory.resolve(BuildModelXmlParser.FILE_PER_ROOT_HEADER);
        if (Files.isRegularFile(header)) {
            result.add(header);
        }
        List<Path> children;
        try (Stream<Path> entries = Files.list(directory)) {
            children = entries.sorted(Comparator.comparing(Path::toString)).toList();
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot list " + directory, e);
        }
        for (Path child : children) {
            if (Files.isDirectory(child)) {
                collectModelFiles(child, result);
            } else if (Files.isRegularFile(child)) {
                String name = child.toString();
                if (name.endsWith(".mpb")) {
                    throw new MpsFileFormatException(
                            child + " is a model in binary persistence, which is not supported.");
                }
                if (name.endsWith(".mps")) {
                    result.add(child);
                }
            }
        }
    }

    private static void readModelsElement(XMLStreamReader reader, Path moduleDirectory, List<Path> result)
            throws XMLStreamException {
        String tag;
        while ((tag = StaxXml.nextChildElement(reader)) != null) {
            if ("modelRoot".equals(tag) && DEFAULT_MODEL_ROOT.equals(StaxXml.attr(reader, "type"))) {
                readDefaultModelRoot(reader, moduleDirectory, result);
            } else {
                StaxXml.skipElement(reader);
            }
        }
    }

    private static void readDefaultModelRoot(XMLStreamReader reader, Path moduleDirectory, List<Path> result)
            throws XMLStreamException {
        Path contentPath = expandInModule(StaxXml.attr(reader, "contentPath"), moduleDirectory);
        if (contentPath == null) {
            StaxXml.skipElement(reader);
            return;
        }
        boolean sawSourceRoot = false;
        String tag;
        while ((tag = StaxXml.nextChildElement(reader)) != null) {
            if ("sourceRoot".equals(tag)) {
                sawSourceRoot = true;
                String location = StaxXml.attr(reader, "location");
                if (location != null) {
                    String cleanLocation = location.replace('\\', '/');
                    result.add(
                            cleanLocation.isEmpty() ? contentPath : contentPath.resolve(cleanLocation).normalize());
                } else {
                    Path path = expandInModule(StaxXml.attr(reader, "path"), moduleDirectory);
                    if (path != null) {
                        result.add(path);
                    }
                }
            }
            StaxXml.skipElement(reader);
        }
        if (!sawSourceRoot) {
            result.add(contentPath);
        }
    }

    /** Expands {@code ${module}} in {@code path}, or returns {@code null} if blank or using another path variable. */
    private static @Nullable Path expandInModule(@Nullable String path, Path moduleDirectory) {
        if (path == null || path.isEmpty()) {
            return null;
        }
        if (path.replace(MODULE_PATH_VARIABLE, "").contains("${")) {
            return null;
        }
        return Path.of(path.replace(MODULE_PATH_VARIABLE, moduleDirectory.toString())).normalize();
    }
}
