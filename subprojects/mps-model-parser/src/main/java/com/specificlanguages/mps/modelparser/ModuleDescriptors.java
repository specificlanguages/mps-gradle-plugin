package com.specificlanguages.mps.modelparser;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/** Reads MPS module descriptors and the module list of MPS projects. */
public final class ModuleDescriptors {
    private static final String PROJECT_DIR_MACRO = "$PROJECT_DIR$";
    private static final String MODULE_MACRO = "${module}";
    /** The default model root type; MPS's {@code PersistenceRegistry.DEFAULT_MODEL_ROOT}. */
    private static final String DEFAULT_MODEL_ROOT = "default";
    /**
     * The types of the model roots that MPS fills with stubs of Java or Kotlin classes and sources: the
     * {@code ModelRootFactory} extensions of MPS and its Java and Kotlin plugins, besides {@code default}.
     */
    private static final Set<String> STUB_MODEL_ROOTS =
            Set.of("java_classes", "jdk", "kotlin_common", "java_source_stubs");

    private ModuleDescriptors() {
    }

    /**
     * Parses the module descriptor at {@code file}: the module, followed by the generators of a language.
     *
     * @throws MpsFileFormatException if the file is not an MPS module descriptor
     */
    public static List<ModuleDescriptor> parse(Path file) {
        try {
            return parse(file, Files.readAllBytes(file));
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read " + file, e);
        }
    }

    /**
     * Parses {@code content}, the module descriptor at {@code file}: the module, followed by the generators of a
     * language. Paths in the descriptor are resolved against the directory of {@code file}.
     *
     * @throws MpsFileFormatException if the content is not an MPS module descriptor
     */
    public static List<ModuleDescriptor> parse(Path file, byte[] content) {
        Element root = Xml.parse(content, file.toString()).getDocumentElement();
        return switch (root.getTagName()) {
            case "language" -> readLanguage(root, file);
            case "solution" -> List.of(readSolution(root, file));
            case "dev-kit" -> List.of(readDevKit(root, file));
            default -> throw new MpsFileFormatException(
                    file + " is not an MPS module descriptor (root element <" + root.getTagName() + ">)");
        };
    }

    /**
     * Reads the module descriptor files listed in {@code modulesXml}, the {@code .mps/modules.xml} file of an MPS
     * project.
     *
     * @throws MpsFileFormatException if the file is not well-formed XML
     * @see #readProjectModulePaths(Path, byte[])
     */
    public static List<Path> readProjectModulePaths(Path modulesXml) {
        try {
            return readProjectModulePaths(modulesXml, Files.readAllBytes(modulesXml));
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read " + modulesXml, e);
        }
    }

    /**
     * Reads the module descriptor files listed in {@code content}, the {@code .mps/modules.xml} file of an MPS project
     * at {@code modulesXml}. The project directory is the parent of the {@code .mps} directory. {@code $PROJECT_DIR$}
     * and relative paths are resolved against it, and paths with other macros are left out.
     *
     * @throws IllegalArgumentException if {@code modulesXml} has no grandparent directory
     * @throws MpsFileFormatException if the content is not well-formed XML
     */
    public static List<Path> readProjectModulePaths(Path modulesXml, byte[] content) {
        Path mpsDirectory = modulesXml.getParent();
        Path projectDirectory = mpsDirectory == null ? null : mpsDirectory.getParent();
        if (projectDirectory == null) {
            throw new IllegalArgumentException(modulesXml + " is not in the .mps directory of a project");
        }
        NodeList modulePaths = Xml.parse(content, modulesXml.toString()).getElementsByTagName("modulePath");
        List<Path> result = new ArrayList<>();
        for (int i = 0; i < modulePaths.getLength(); i++) {
            String path = ((Element) modulePaths.item(i)).getAttribute("path");
            if (path.startsWith(PROJECT_DIR_MACRO)) {
                String relative = path.substring(PROJECT_DIR_MACRO.length()).replaceFirst("^[/\\\\]+", "");
                result.add(projectDirectory.resolve(relative).normalize());
            } else if (!path.contains("$")) {
                result.add(projectDirectory.resolve(path).normalize());
            }
        }
        return result;
    }

    /** Validates and defensively copies a scope-to-dependencies map, keeping insertion order. */
    static Map<String, List<ModuleId>> copyDependencies(Map<String, List<ModuleId>> dependencies) {
        Objects.requireNonNull(dependencies, "dependencies");
        Map<String, List<ModuleId>> copy = new LinkedHashMap<>();
        for (Map.Entry<String, List<ModuleId>> entry : dependencies.entrySet()) {
            String scope = Objects.requireNonNull(entry.getKey(), "dependency scope");
            if (scope.isBlank()) {
                throw new IllegalArgumentException("Dependency scope must not be blank");
            }
            copy.put(scope, List.copyOf(Objects.requireNonNull(entry.getValue(), "dependencies for scope " + scope)));
        }
        return Collections.unmodifiableMap(copy);
    }

    /** A language and its generators, each a module of its own. */
    private static List<ModuleDescriptor> readLanguage(Element element, Path file) {
        String name = element.getAttribute("namespace");
        ModelModuleParts parts = readModelModuleParts(element, file, name, MODULE_MACRO + "/source_gen");
        List<Generator> generators = Xml.grandchildElements(element, "generators", "generator").stream()
                .map(generator -> readGenerator(generator, file, parts.id()))
                .toList();
        List<ModuleDescriptor> result = new ArrayList<>(1 + generators.size());
        result.add(new Language(
                name,
                parts.id(),
                file,
                parts.dependencies(),
                moduleIds(element, "extendedLanguages", "extendedLanguage"),
                moduleIds(element, "runtime", "dependency"),
                generators.stream().map(Generator::id).toList(),
                parts.javaFacet(),
                parts.testsFacet(),
                parts.plainTextFacet(),
                parts.documentationFacet(),
                parts.modelRootDirectories(),
                parts.defaultModelRootDirectories(),
                parts.outputRoot()));
        result.addAll(generators);
        return List.copyOf(result);
    }

    private static Generator readGenerator(Element element, Path file, ModuleId sourceLanguage) {
        String name = element.getAttribute("namespace");
        if (name.isEmpty()) {
            name = element.getAttribute("generatorUID");
        }
        if (name.isEmpty()) {
            name = element.getAttribute("name");
        }
        ModelModuleParts parts = readModelModuleParts(element, file, name, MODULE_MACRO + "/generator/source_gen");
        return new Generator(
                name,
                parts.id(),
                file,
                sourceLanguage,
                parts.dependencies(),
                Xml.grandchildElements(element, "external-templates", "generator").stream()
                        .map(generator -> ModuleId.ofReference(generator.getAttribute("generatorUID")))
                        .toList(),
                parts.javaFacet(),
                parts.testsFacet(),
                parts.plainTextFacet(),
                parts.documentationFacet(),
                parts.modelRootDirectories(),
                parts.defaultModelRootDirectories(),
                parts.outputRoot());
    }

    private static Solution readSolution(Element element, Path file) {
        String name = element.getAttribute("name");
        ModelModuleParts parts = readModelModuleParts(element, file, name, MODULE_MACRO + "/source_gen");
        return new Solution(
                name,
                parts.id(),
                file,
                parts.dependencies(),
                parts.javaFacet(),
                parts.testsFacet(),
                parts.plainTextFacet(),
                parts.documentationFacet(),
                parts.modelRootDirectories(),
                parts.defaultModelRootDirectories(),
                parts.outputRoot());
    }

    private static DevKit readDevKit(Element element, Path file) {
        return new DevKit(
                element.getAttribute("name"),
                new ModuleId(element.getAttribute("uuid")),
                file,
                Xml.childElements(element, "exported-language").stream()
                        .map(exported -> ModuleId.ofReference(exported.getAttribute("name")))
                        .toList(),
                moduleIds(element, "exported-solutions", "exported-solution"),
                moduleIds(element, "extendedDevKits", "extendedDevKit"));
    }

    private record ModelModuleParts(
            ModuleId id,
            Map<String, List<ModuleId>> dependencies,
            @Nullable JavaFacet javaFacet,
            @Nullable TestsFacet testsFacet,
            @Nullable PlainTextFacet plainTextFacet,
            @Nullable DocumentationFacet documentationFacet,
            List<Path> modelRootDirectories,
            List<Path> defaultModelRootDirectories,
            @Nullable Path outputRoot) {}

    private static ModelModuleParts readModelModuleParts(
            Element element, Path file, String name, String defaultOutputPath) {
        Path moduleDirectory = Objects.requireNonNull(file.getParent(), "parent of file");

        String outputPath = element.hasAttribute("generatorOutputPath")
                ? element.getAttribute("generatorOutputPath")
                : defaultOutputPath;
        Path outputRoot = outputPath.isBlank() ? null : expandInModule(outputPath, moduleDirectory);

        List<Element> facets = Xml.grandchildElements(element, "facets", "facet");
        JavaFacet javaFacet = null;
        TestsFacet testsFacet = null;
        PlainTextFacet plainTextFacet = null;
        DocumentationFacet documentationFacet = null;
        for (Element facet : facets) {
            switch (facet.getAttribute("type")) {
                case "java" -> {
                    if (javaFacet == null) javaFacet = readJavaFacet(facet, moduleDirectory);
                }
                case "tests" -> {
                    if (testsFacet == null) testsFacet = new TestsFacet(moduleDirectory.resolve("test_gen"));
                }
                case "plaintext" -> {
                    if (plainTextFacet == null) {
                        plainTextFacet = new PlainTextFacet(facet.hasAttribute("root")
                                ? expandInModule(facet.getAttribute("root"), moduleDirectory)
                                : outputRoot);
                    }
                }
                case "documentation" -> {
                    if (documentationFacet == null) {
                        documentationFacet = new DocumentationFacet(readDocumentationDirectory(facet, moduleDirectory));
                    }
                }
                default -> {}
            }
        }

        List<Path> modelRootDirectories = new ArrayList<>();
        List<Path> defaultModelRootDirectories = new ArrayList<>();
        for (Element modelRoot : Xml.grandchildElements(element, "models", "modelRoot")) {
            List<Path> directories = modelRootDirectories(modelRoot, moduleDirectory);
            modelRootDirectories.addAll(directories);
            String type = modelRoot.getAttribute("type");
            if (DEFAULT_MODEL_ROOT.equals(type)) {
                if (directories.size() < modelRootPathCount(modelRoot)) {
                    throw new MpsFileFormatException("A model root of " + name + " in " + file
                            + " is under a path variable other than " + MODULE_MACRO + ", which is not supported.");
                }
                defaultModelRootDirectories.addAll(directories);
            } else if (!STUB_MODEL_ROOTS.contains(type)) {
                throw new MpsFileFormatException("A model root of " + name + " in " + file + " has the type '" + type
                        + "', which is not supported. Supported are '" + DEFAULT_MODEL_ROOT
                        + "' and the stub model roots " + STUB_MODEL_ROOTS.stream().sorted().toList() + ".");
            }
        }

        return new ModelModuleParts(
                new ModuleId(element.getAttribute("uuid")),
                readDependencies(element, name, file),
                javaFacet,
                testsFacet,
                plainTextFacet,
                documentationFacet,
                modelRootDirectories,
                defaultModelRootDirectories,
                outputRoot);
    }

    private static JavaFacet readJavaFacet(Element facet, Path moduleDirectory) {
        JavaCompile compile = switch (facet.getAttribute("compile")) {
            case "ext" -> JavaCompile.EXT;
            case "off" -> JavaCompile.OFF;
            default -> JavaCompile.MPS;
        };
        Path classesDirectory = hasNoSettings(facet)
                ? moduleDirectory.resolve("classes_gen")
                : generatedClassesDirectory(facet, moduleDirectory);
        List<Path> libraries = new ArrayList<>();
        for (Element library : Xml.childElements(facet, "library")) {
            Path location = expandInModule(library.getAttribute("location"), moduleDirectory);
            if (location != null) {
                libraries.add(location);
            }
        }
        return new JavaFacet(compile, classesDirectory, libraries);
    }

    private static @Nullable Path readDocumentationDirectory(Element facet, Path moduleDirectory) {
        if (facet.hasAttribute("doc_src")) {
            return expandInModule(facet.getAttribute("doc_src"), moduleDirectory);
        }
        return hasNoSettings(facet) ? moduleDirectory.resolve("doc_gen") : null;
    }

    /** Whether {@code facet} has no attributes other than {@code type} and no child elements. */
    private static boolean hasNoSettings(Element facet) {
        return facet.getAttributes().getLength() == (facet.hasAttribute("type") ? 1 : 0)
                && Xml.childElements(facet).isEmpty();
    }

    /** The path of the first {@code classes} entry of {@code javaFacet} marked {@code generated="true"}, if any. */
    private static @Nullable Path generatedClassesDirectory(Element javaFacet, Path moduleDirectory) {
        for (Element classes : Xml.childElements(javaFacet, "classes")) {
            if (Boolean.parseBoolean(classes.getAttribute("generated"))) {
                String path = classes.getAttribute("path");
                return path.isEmpty() ? null : expandInModule(path, moduleDirectory);
            }
        }
        return null;
    }

    private static List<ModuleId> moduleIds(Element element, String parentTagName, String tagName) {
        return Xml.grandchildElements(element, parentTagName, tagName).stream()
                .map(reference -> ModuleId.ofReference(reference.getTextContent()))
                .toList();
    }

    /**
     * The module IDs of the dependencies of {@code element}, grouped by their {@code scope} attribute (or
     * {@link ModuleDescriptor#SCOPE_DEFAULT} when omitted).
     */
    private static Map<String, List<ModuleId>> readDependencies(Element element, String name, Path file) {
        Map<String, List<ModuleId>> result = new LinkedHashMap<>();
        for (Element dependency : Xml.grandchildElements(element, "dependencies", "dependency")) {
            String scope;
            if (!dependency.hasAttribute("scope")) {
                scope = ModuleDescriptor.SCOPE_DEFAULT;
            } else {
                scope = dependency.getAttribute("scope");
                if (scope.isBlank()) {
                    throw new MpsFileFormatException(
                            "A dependency of " + name + " in " + file + " has a blank scope attribute.");
                }
            }
            result.computeIfAbsent(scope, ignored -> new ArrayList<>())
                    .add(ModuleId.ofReference(dependency.getTextContent()));
        }
        return result;
    }

    /** Expands {@code ${module}} in {@code path}, or returns null if the path uses another path variable. */
    private static @Nullable Path expandInModule(String path, Path moduleDirectory) {
        return path.replace(MODULE_MACRO, "").contains("${") ? null : expand(path, moduleDirectory);
    }

    private static Path expand(String path, Path moduleDirectory) {
        return Path.of(path.replace(MODULE_MACRO, moduleDirectory.toString())).normalize();
    }

    /**
     * The directories that {@code modelRoot} points to: its content path, or the source roots in it. Paths under path
     * variables other than {@code ${module}} are left out.
     */
    private static List<Path> modelRootDirectories(Element modelRoot, Path moduleDirectory) {
        Path contentPath = expandInModule(modelRoot.getAttribute("contentPath"), moduleDirectory);
        if (contentPath == null) {
            return List.of();
        }
        List<Element> sourceRoots = Xml.childElements(modelRoot, "sourceRoot");
        if (sourceRoots.isEmpty()) {
            return List.of(contentPath);
        }
        List<Path> result = new ArrayList<>();
        for (Element sourceRoot : sourceRoots) {
            String location = sourceRoot.getAttribute("location");
            if (!location.isEmpty()) {
                result.add(contentPath.resolve(location).normalize());
            } else {
                Path path = expandInModule(sourceRoot.getAttribute("path"), moduleDirectory);
                if (path != null) {
                    result.add(path);
                }
            }
        }
        return result;
    }

    /** The number of directories that {@code modelRoot} points to, whether under path variables or not. */
    private static int modelRootPathCount(Element modelRoot) {
        return Math.max(1, Xml.childElements(modelRoot, "sourceRoot").size());
    }
}
