package com.specificlanguages.mps.deps.xml;

import com.specificlanguages.mps.deps.BuildLanguageIds;
import com.specificlanguages.mps.deps.NodeReference;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import org.jspecify.annotations.Nullable;

/**
 * Streams MPS build models in XML persistence version 9 (single-file {@code .mps} and file-per-root {@code .model} +
 * {@code *.mpsr}) and extracts the minimal {@link XmlBuildProject} metadata needed by
 * {@code mps.buildsFromBuildSolutions(...)}.
 *
 * <p>Only {@code BuildProject} root nodes and their five relevant fields ({@code reference}, {@code name},
 * {@code antBuildScript}, {@code testBuild}, and {@code dependencies}) are inspected; non-{@code BuildProject} roots
 * and unrelated subtrees ({@code macros}, {@code parts}, {@code layout}, {@code aspects}) are skipped without building
 * a DOM or node tree.
 */
public final class BuildModelXmlParser {
    static final String FILE_PER_ROOT_HEADER = ".model";
    private static final String FILE_PER_ROOT_ROOT_EXTENSION = ".mpsr";
    private static final long BUILD_PROJECT_DEPENDENCIES_LINK_ID = 5617550519002745381L;
    private static final long BUILD_PROJECT_DEPENDENCY_CONCEPT_ID = 4993211115183325728L;
    private static final long BUILD_PROJECT_DEPENDENCY_SCRIPT_LINK_ID = 5617550519002745380L;

    /** Opens an {@link InputStream} for a file, or returns {@code null} if the file does not exist. */
    @FunctionalInterface
    public interface FileOpener {
        @Nullable InputStream open(Path file) throws IOException;
    }

    private enum ConceptKind {
        BUILD_PROJECT,
        BUILD_PROJECT_DEPENDENCY,
        BUILD_SOURCE_PROJECT_RELATIVE_PATH,
        BUILD_MODULE_TESTS_PLUGIN,
        OTHER,
    }

    private record ConceptInfo(ConceptKind kind, String name) {}

    private enum Role {
        NAME,
        INTERNAL_BASE_DIRECTORY,
        FILE_NAME,
        SCRIPTS_DIR,
        PLUGINS,
        DEPENDENCIES,
        DEPENDENCY_SCRIPT,
        COMPOSITE_PART,
        COMPOSITE_HEAD,
        COMPOSITE_TAIL,
    }

    private record DependencyEntry(String nodeId, @Nullable NodeReference target) {}

    private enum ModelKind {
        SINGLE_FILE,
        FILE_PER_ROOT_HEADER,
        FILE_PER_ROOT_ROOT,
    }

    private record StreamResult(String modelId, List<XmlBuildProject> projects) {}

    private BuildModelXmlParser() {}

    /**
     * Parses build projects from {@code modelFile} ({@code .mps}, {@code .model} header, or file-per-root directory)
     * streaming directly from disk.
     */
    public static List<XmlBuildProject> parse(Path modelFile, Path buildSolutionDirectory) {
        return parse(modelFile, buildSolutionDirectory, Files::newInputStream);
    }

    /**
     * Parses build projects from {@code modelFile} ({@code .mps}, {@code .model} header, or file-per-root directory)
     * opening each file through {@code opener}. Returns an empty list if {@code opener} returns {@code null} for the
     * model file or {@code .model} header.
     */
    public static List<XmlBuildProject> parse(Path modelFile, Path buildSolutionDirectory, FileOpener opener) {
        try {
            if (Files.isDirectory(modelFile)) {
                Path header = modelFile.resolve(FILE_PER_ROOT_HEADER);
                if (!Files.isRegularFile(header)) {
                    throw new MpsFileFormatException(modelFile + " is not a file-per-root MPS model (missing "
                            + FILE_PER_ROOT_HEADER + " header file)");
                }
                return parseFilePerRoot(modelFile, header, buildSolutionDirectory, opener);
            }
            if (isFilePerRootHeader(modelFile)) {
                Path directory = modelFile.toAbsolutePath().getParent();
                if (directory == null) {
                    throw new MpsFileFormatException(modelFile + " has no parent directory");
                }
                return parseFilePerRoot(directory, modelFile, buildSolutionDirectory, opener);
            }
            try (InputStream content = opener.open(modelFile)) {
                if (content == null) {
                    return List.of();
                }
                return parse(content, modelFile.toString(), buildSolutionDirectory);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read " + modelFile, e);
        }
    }

    /** Parses build projects from a single-file {@code .mps} model's XML bytes. */
    public static List<XmlBuildProject> parse(byte[] content, String fileName, Path buildSolutionDirectory) {
        return parse(new ByteArrayInputStream(content), fileName, buildSolutionDirectory);
    }

    /** Streams build projects from a single-file {@code .mps} model's XML stream. */
    public static List<XmlBuildProject> parse(InputStream content, String fileName, Path buildSolutionDirectory) {
        return parseStream(content, fileName, buildSolutionDirectory, ModelKind.SINGLE_FILE, null).projects();
    }

    private static boolean isFilePerRootHeader(Path file) {
        Path fileName = file.getFileName();
        return fileName != null && FILE_PER_ROOT_HEADER.equals(fileName.toString());
    }

    private static List<XmlBuildProject> parseFilePerRoot(
            Path directory, Path headerFile, Path buildSolutionDirectory, FileOpener opener) throws IOException {
        String modelId;
        try (InputStream headerStream = opener.open(headerFile)) {
            if (headerStream == null) {
                return List.of();
            }
            modelId = parseStream(
                            headerStream,
                            headerFile.toString(),
                            buildSolutionDirectory,
                            ModelKind.FILE_PER_ROOT_HEADER,
                            null)
                    .modelId();
        }

        List<Path> rootPaths;
        try (Stream<Path> entries = Files.list(directory)) {
            rootPaths = entries.filter(Files::isRegularFile)
                    .filter(entry -> entry.toString().endsWith(FILE_PER_ROOT_ROOT_EXTENSION))
                    .sorted(Comparator.comparing(Path::toString))
                    .toList();
        }

        List<XmlBuildProject> projects = new ArrayList<>();
        for (Path rootPath : rootPaths) {
            try (InputStream rootStream = opener.open(rootPath)) {
                if (rootStream == null) {
                    continue;
                }
                projects.addAll(parseStream(
                                rootStream,
                                rootPath.toString(),
                                buildSolutionDirectory,
                                ModelKind.FILE_PER_ROOT_ROOT,
                                modelId)
                        .projects());
            }
        }
        return List.copyOf(projects);
    }

    private static StreamResult parseStream(
            InputStream content,
            String fileName,
            Path buildSolutionDirectory,
            ModelKind modelKind,
            @Nullable String expectedModelId) {
        try {
            XMLStreamReader reader = StaxXml.openReader(content, fileName);
            try {
                return new ModelStreamReader(reader, fileName, buildSolutionDirectory, modelKind, expectedModelId)
                        .read();
            } finally {
                reader.close();
            }
        } catch (XMLStreamException e) {
            throw new MpsFileFormatException(fileName + " is not well-formed XML: " + e.getMessage(), e);
        }
    }

    private static final class ModelStreamReader {
        private final XMLStreamReader reader;
        private final String fileName;
        private final Path buildSolutionDirectory;
        private final ModelKind modelKind;
        private final @Nullable String expectedModelId;
        private final Map<String, String> imports = new HashMap<>();
        private final Registry registry = new Registry();
        private String modelId = "";

        ModelStreamReader(
                XMLStreamReader reader,
                String fileName,
                Path buildSolutionDirectory,
                ModelKind modelKind,
                @Nullable String expectedModelId) {
            this.reader = reader;
            this.fileName = fileName;
            this.buildSolutionDirectory = buildSolutionDirectory;
            this.modelKind = modelKind;
            this.expectedModelId = expectedModelId;
        }

        StreamResult read() throws XMLStreamException {
            String rootTag = StaxXml.moveToRootElement(reader, fileName);
            if (!"model".equals(rootTag)) {
                throw new MpsFileFormatException(
                        fileName + " is not an MPS model in XML persistence (root element <" + rootTag + ">)");
            }
            modelId = modelIdOf(StaxXml.attrOrEmpty(reader, "ref"));
            validateContentKind(StaxXml.attrOrEmpty(reader, "content"));

            String persistence = null;
            List<XmlBuildProject> projects = new ArrayList<>();
            int rootNodeCount = 0;

            String tag;
            while ((tag = StaxXml.nextChildElement(reader)) != null) {
                switch (tag) {
                    case "persistence" -> {
                        if (persistence == null) {
                            persistence = StaxXml.attrOrEmpty(reader, "version");
                        }
                        StaxXml.skipElement(reader);
                    }
                    case "imports" -> readImports();
                    case "registry" -> readRegistry();
                    case "node" -> {
                        validatePersistence(persistence);
                        if (modelKind == ModelKind.FILE_PER_ROOT_HEADER) {
                            throw new MpsFileFormatException(
                                    fileName + " is a file-per-root model header and must not contain root nodes");
                        }
                        rootNodeCount++;
                        if (modelKind == ModelKind.FILE_PER_ROOT_ROOT && rootNodeCount > 1) {
                            throw new MpsFileFormatException(
                                    fileName + " contains " + rootNodeCount + " root nodes, expected at most 1");
                        }
                        XmlBuildProject project = readRootNode();
                        if (project != null) {
                            projects.add(project);
                        }
                    }
                    default -> StaxXml.skipElement(reader);
                }
            }
            validatePersistence(persistence);
            return new StreamResult(modelId, List.copyOf(projects));
        }

        private void validateContentKind(String contentKind) {
            if (modelKind == ModelKind.FILE_PER_ROOT_HEADER && !"header".equals(contentKind)) {
                throw new MpsFileFormatException(fileName
                        + " is not a file-per-root model header (expected content=\"header\", found \""
                        + contentKind
                        + "\")");
            }
            if (modelKind == ModelKind.FILE_PER_ROOT_ROOT) {
                if (!"root".equals(contentKind)) {
                    throw new MpsFileFormatException(fileName
                            + " is not a file-per-root model root (expected content=\"root\", found \""
                            + contentKind
                            + "\")");
                }
                if (expectedModelId != null && !expectedModelId.equals(modelId)) {
                    String actualModelId = modelId.isEmpty() ? "(none)" : modelId;
                    throw new MpsFileFormatException(
                            fileName + " belongs to model " + actualModelId + ", expected " + expectedModelId);
                }
            }
        }

        private void validatePersistence(@Nullable String persistence) {
            if (!"9".equals(persistence)) {
                throw new MpsFileFormatException(
                        fileName + " uses model persistence version " + persistence + ", only version 9 is supported");
            }
        }

        private void readImports() throws XMLStreamException {
            String tag;
            while ((tag = StaxXml.nextChildElement(reader)) != null) {
                if ("import".equals(tag)) {
                    String index = StaxXml.attrOrEmpty(reader, "index");
                    String importedModelId = modelIdOf(StaxXml.attrOrEmpty(reader, "ref"));
                    if (!index.isEmpty() && !importedModelId.isEmpty()) {
                        imports.put(index, importedModelId);
                    }
                }
                StaxXml.skipElement(reader);
            }
        }

        private void readRegistry() throws XMLStreamException {
            String tag;
            while ((tag = StaxXml.nextChildElement(reader)) != null) {
                if ("language".equals(tag)) {
                    readRegistryLanguage(StaxXml.attrOrEmpty(reader, "id"));
                } else {
                    StaxXml.skipElement(reader);
                }
            }
        }

        private void readRegistryLanguage(String languageId) throws XMLStreamException {
            String tag;
            while ((tag = StaxXml.nextChildElement(reader)) != null) {
                if ("concept".equals(tag)) {
                    long conceptId = parseId(StaxXml.attrOrEmpty(reader, "id"));
                    String conceptIndex = StaxXml.attrOrEmpty(reader, "index");
                    String conceptName = StaxXml.attrOrEmpty(reader, "name");
                    registry.addConcept(conceptIndex, new ConceptInfo(classifyConcept(languageId, conceptId), conceptName));
                    if (BuildLanguageIds.LANG_CORE_ID.equals(languageId)
                            || BuildLanguageIds.LANG_BUILD_ID.equals(languageId)) {
                        readRegistryFeatures(languageId);
                    } else {
                        StaxXml.skipElement(reader);
                    }
                } else {
                    StaxXml.skipElement(reader);
                }
            }
        }

        private void readRegistryFeatures(String languageId) throws XMLStreamException {
            String tag;
            while ((tag = StaxXml.nextChildElement(reader)) != null) {
                if ("property".equals(tag) || "child".equals(tag) || "reference".equals(tag)) {
                    long featureId = parseId(StaxXml.attrOrEmpty(reader, "id"));
                    Role role = classifyRole(languageId, tag, featureId);
                    if (role != null) {
                        registry.addRole(StaxXml.attrOrEmpty(reader, "index"), role);
                    }
                }
                StaxXml.skipElement(reader);
            }
        }

        private @Nullable XmlBuildProject readRootNode() throws XMLStreamException {
            ConceptInfo concept = requireConcept(StaxXml.attrOrEmpty(reader, "concept"));
            if (concept.kind() != ConceptKind.BUILD_PROJECT) {
                StaxXml.skipElement(reader);
                return null;
            }
            return readBuildProject();
        }

        private XmlBuildProject readBuildProject() throws XMLStreamException {
            String projectId = StaxXml.attrOrEmpty(reader, "id");
            String name = null;
            String internalBaseDirectory = null;
            String scriptFileName = null;
            boolean sawScriptsDir = false;
            String scriptsDirRelative = null;
            String unsupportedScriptsDirConcept = null;
            boolean testBuild = false;
            List<DependencyEntry> dependencyEntries = new ArrayList<>();

            String tag;
            while ((tag = StaxXml.nextChildElement(reader)) != null) {
                Role role = registry.role(StaxXml.attr(reader, "role"));
                if ("property".equals(tag)) {
                    if (role == Role.NAME) {
                        name = StaxXml.attrOrEmpty(reader, "value");
                    } else if (role == Role.INTERNAL_BASE_DIRECTORY) {
                        internalBaseDirectory = StaxXml.attrOrEmpty(reader, "value");
                    } else if (role == Role.FILE_NAME) {
                        scriptFileName = StaxXml.attrOrEmpty(reader, "value");
                    }
                    StaxXml.skipElement(reader);
                } else if ("node".equals(tag)) {
                    if (role == Role.SCRIPTS_DIR && !sawScriptsDir) {
                        sawScriptsDir = true;
                        ConceptInfo scriptsConcept = requireConcept(StaxXml.attrOrEmpty(reader, "concept"));
                        if (scriptsConcept.kind() == ConceptKind.BUILD_SOURCE_PROJECT_RELATIVE_PATH) {
                            scriptsDirRelative = readProjectRelativePath();
                        } else {
                            unsupportedScriptsDirConcept = scriptsConcept.name();
                            StaxXml.skipElement(reader);
                        }
                    } else if (role == Role.PLUGINS) {
                        ConceptInfo pluginConcept = registry.concept(StaxXml.attrOrEmpty(reader, "concept"));
                        if (pluginConcept != null && pluginConcept.kind() == ConceptKind.BUILD_MODULE_TESTS_PLUGIN) {
                            testBuild = true;
                        }
                        StaxXml.skipElement(reader);
                    } else if (role == Role.DEPENDENCIES) {
                        ConceptInfo depConcept = registry.concept(StaxXml.attrOrEmpty(reader, "concept"));
                        if (depConcept != null && depConcept.kind() == ConceptKind.BUILD_PROJECT_DEPENDENCY) {
                            dependencyEntries.add(readDependency());
                        } else {
                            StaxXml.skipElement(reader);
                        }
                    } else {
                        StaxXml.skipElement(reader);
                    }
                } else {
                    StaxXml.skipElement(reader);
                }
            }

            if (name == null || name.isEmpty()) {
                throw new MpsFileFormatException(fileName + ": build project " + projectId + " has no name");
            }
            if (unsupportedScriptsDirConcept != null) {
                throw new MpsFileFormatException(fileName + ": scripts directory of build project " + name
                        + " has an unsupported path (concept " + unsupportedScriptsDirConcept + ")");
            }

            List<NodeReference> dependencies = resolveDependencies(dependencyEntries, name);

            Path baseDirectory = buildSolutionDirectory
                    .resolve(BuildLanguageIds.baseRelative(internalBaseDirectory))
                    .normalize();
            Path antBuildScript =
                    BuildLanguageIds.resolveAntBuildScript(baseDirectory, scriptsDirRelative, scriptFileName);

            return new XmlBuildProject(
                    new NodeReference(modelId, projectId), name, antBuildScript, testBuild, dependencies);
        }

        private List<NodeReference> resolveDependencies(List<DependencyEntry> dependencyEntries, String projectName) {
            List<NodeReference> dependencies = new ArrayList<>(dependencyEntries.size());
            for (DependencyEntry entry : dependencyEntries) {
                NodeReference target = entry.target();
                if (target == null) {
                    throw new MpsFileFormatException(fileName + ": build project dependency " + entry.nodeId()
                            + " of build project " + projectName + " has no target script");
                }
                dependencies.add(target);
            }
            return dependencies;
        }

        private DependencyEntry readDependency() throws XMLStreamException {
            String depId = StaxXml.attrOrEmpty(reader, "id");
            NodeReference target = null;
            String tag;
            while ((tag = StaxXml.nextChildElement(reader)) != null) {
                if ("ref".equals(tag) && registry.role(StaxXml.attr(reader, "role")) == Role.DEPENDENCY_SCRIPT) {
                    target = decodeReference();
                }
                StaxXml.skipElement(reader);
            }
            return new DependencyEntry(depId, target);
        }

        private @Nullable NodeReference decodeReference() {
            String target = StaxXml.attr(reader, "node");
            if (target != null && !target.isEmpty()) {
                return new NodeReference(modelId, target);
            }
            String to = StaxXml.attr(reader, "to");
            if (to != null) {
                int colon = to.indexOf(':');
                if (colon > 0 && colon < to.length() - 1) {
                    String importedModelId = imports.get(to.substring(0, colon));
                    if (importedModelId != null) {
                        return new NodeReference(importedModelId, to.substring(colon + 1));
                    }
                }
            }
            return null;
        }

        private String readProjectRelativePath() throws XMLStreamException {
            List<String> segments = new ArrayList<>();
            boolean readCompositePart = false;
            String tag;
            while ((tag = StaxXml.nextChildElement(reader)) != null) {
                if (!readCompositePart
                        && "node".equals(tag)
                        && registry.role(StaxXml.attr(reader, "role")) == Role.COMPOSITE_PART) {
                    readCompositePart = true;
                    readCompositePath(segments);
                } else {
                    StaxXml.skipElement(reader);
                }
            }
            return String.join("/", segments);
        }

        private void readCompositePath(List<String> segments) throws XMLStreamException {
            int insertAt = segments.size();
            String head = null;
            boolean readTail = false;
            String tag;
            while ((tag = StaxXml.nextChildElement(reader)) != null) {
                Role role = registry.role(StaxXml.attr(reader, "role"));
                if ("property".equals(tag) && role == Role.COMPOSITE_HEAD) {
                    head = StaxXml.attr(reader, "value");
                    StaxXml.skipElement(reader);
                } else if (!readTail && "node".equals(tag) && role == Role.COMPOSITE_TAIL) {
                    readTail = true;
                    readCompositePath(segments);
                } else {
                    StaxXml.skipElement(reader);
                }
            }
            if (head != null && !head.isEmpty()) {
                segments.add(insertAt, head);
            }
        }

        private ConceptInfo requireConcept(String conceptIndex) {
            ConceptInfo concept = registry.concept(conceptIndex);
            if (concept == null) {
                throw new MpsFileFormatException(
                        fileName + ": concept index " + conceptIndex + " is missing from the registry");
            }
            return concept;
        }

        private long parseId(String id) {
            try {
                return Long.parseLong(id);
            } catch (NumberFormatException e) {
                throw new MpsFileFormatException(fileName + ": invalid id '" + id + "' in the registry", e);
            }
        }
    }

    private static ConceptKind classifyConcept(String languageId, long conceptId) {
        if (BuildLanguageIds.LANG_BUILD_ID.equals(languageId)) {
            if (conceptId == BuildLanguageIds.BUILD_PROJECT_CONCEPT_ID) {
                return ConceptKind.BUILD_PROJECT;
            }
            if (conceptId == BUILD_PROJECT_DEPENDENCY_CONCEPT_ID) {
                return ConceptKind.BUILD_PROJECT_DEPENDENCY;
            }
            if (conceptId == BuildLanguageIds.BUILD_SOURCE_PROJECT_RELATIVE_PATH_CONCEPT_ID) {
                return ConceptKind.BUILD_SOURCE_PROJECT_RELATIVE_PATH;
            }
        } else if (BuildLanguageIds.LANG_BUILD_MPS_TESTS_ID.equals(languageId)
                && conceptId == BuildLanguageIds.BUILD_MODULE_TESTS_PLUGIN_CONCEPT_ID) {
            return ConceptKind.BUILD_MODULE_TESTS_PLUGIN;
        }
        return ConceptKind.OTHER;
    }

    private static @Nullable Role classifyRole(String languageId, String tag, long featureId) {
        if (BuildLanguageIds.LANG_CORE_ID.equals(languageId)
                && "property".equals(tag)
                && featureId == BuildLanguageIds.INAMED_NAME_PROPERTY_ID) {
            return Role.NAME;
        }
        if (!BuildLanguageIds.LANG_BUILD_ID.equals(languageId)) {
            return null;
        }
        return switch (tag) {
            case "property" -> {
                if (featureId == BuildLanguageIds.BUILD_PROJECT_INTERNAL_BASE_DIRECTORY_PROPERTY_ID) {
                    yield Role.INTERNAL_BASE_DIRECTORY;
                }
                if (featureId == BuildLanguageIds.BUILD_PROJECT_FILE_NAME_PROPERTY_ID) {
                    yield Role.FILE_NAME;
                }
                if (featureId == BuildLanguageIds.BUILD_COMPOSITE_PATH_HEAD_PROPERTY_ID) {
                    yield Role.COMPOSITE_HEAD;
                }
                yield null;
            }
            case "child" -> {
                if (featureId == BuildLanguageIds.BUILD_PROJECT_SCRIPTS_DIR_LINK_ID) {
                    yield Role.SCRIPTS_DIR;
                }
                if (featureId == BuildLanguageIds.BUILD_PROJECT_PLUGINS_LINK_ID) {
                    yield Role.PLUGINS;
                }
                if (featureId == BUILD_PROJECT_DEPENDENCIES_LINK_ID) {
                    yield Role.DEPENDENCIES;
                }
                if (featureId == BuildLanguageIds.BUILD_RELATIVE_PATH_COMPOSITE_PART_LINK_ID) {
                    yield Role.COMPOSITE_PART;
                }
                if (featureId == BuildLanguageIds.BUILD_COMPOSITE_PATH_TAIL_LINK_ID) {
                    yield Role.COMPOSITE_TAIL;
                }
                yield null;
            }
            case "reference" -> featureId == BUILD_PROJECT_DEPENDENCY_SCRIPT_LINK_ID
                    ? Role.DEPENDENCY_SCRIPT
                    : null;
            default -> null;
        };
    }

    /**
     * Strips the trailing {@code (modelName)} and, on regular {@code r:} models, any leading {@code moduleId/} prefix
     * so model references from {@code <model ref>} and {@code <import ref>} match.
     */
    private static String modelIdOf(String ref) {
        String trimmed = ref.trim();
        if (trimmed.isEmpty()) {
            return "";
        }
        int parenthesis = trimmed.indexOf('(');
        String withoutName = parenthesis < 0 ? trimmed : trimmed.substring(0, parenthesis);
        int slash = withoutName.indexOf('/');
        return slash >= 0 && withoutName.startsWith("r:", slash + 1) ? withoutName.substring(slash + 1) : withoutName;
    }

    private static final class Registry {
        private final Map<String, ConceptInfo> concepts = new HashMap<>();
        private final Map<String, Role> roles = new HashMap<>();

        void addConcept(String index, ConceptInfo info) {
            concepts.put(index, info);
        }

        void addRole(String index, Role role) {
            roles.put(index, role);
        }

        @Nullable ConceptInfo concept(String index) {
            return concepts.get(index);
        }

        @Nullable Role role(@Nullable String index) {
            return index == null ? null : roles.get(index);
        }
    }
}
