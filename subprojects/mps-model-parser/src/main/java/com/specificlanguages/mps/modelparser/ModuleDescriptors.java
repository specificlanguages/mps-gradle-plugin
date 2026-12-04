package com.specificlanguages.mps.modelparser;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/** Reads MPS module descriptors and the module list of MPS projects. */
public final class ModuleDescriptors {
    private static final String PROJECT_DIR_MACRO = "$PROJECT_DIR$";
    private static final String MODULE_MACRO = "${module}";

    private ModuleDescriptors() {
    }

    /**
     * Parses the module descriptor at {@code file}.
     *
     * @throws MpsFileFormatException if the file is not an MPS module descriptor
     */
    public static ModuleDescriptor parse(Path file) {
        try {
            return parse(file, Files.readAllBytes(file));
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read " + file, e);
        }
    }

    /**
     * Parses {@code content}, the module descriptor at {@code file}. Paths in the descriptor are resolved against the
     * directory of {@code file}.
     *
     * @throws MpsFileFormatException if the content is not an MPS module descriptor
     */
    public static ModuleDescriptor parse(Path file, byte[] content) {
        Element root = Xml.parse(content, file.toString()).getDocumentElement();
        return switch (root.getTagName()) {
            case "language" -> readModule(root, file, ModuleKind.LANGUAGE, root.getAttribute("namespace"));
            case "solution" -> readModule(root, file, ModuleKind.SOLUTION, root.getAttribute("name"));
            case "dev-kit" -> new ModuleDescriptor(
                    ModuleKind.DEVKIT,
                    root.getAttribute("name"),
                    root.getAttribute("uuid"),
                    file,
                    List.of(),
                    List.of(),
                    List.of(),
                    List.of(),
                    List.of(),
                    List.of(),
                    JavaCompile.NONE,
                    Optional.empty(),
                    false,
                    List.of(),
                    Xml.childElements(root, "exported-language").stream()
                            .map(element -> moduleId(element.getAttribute("name")))
                            .collect(Collectors.toList()),
                    moduleReferences(root, "exported-solutions", "exported-solution"),
                    moduleReferences(root, "extendedDevKits", "extendedDevKit"));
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

    private static ModuleDescriptor readModule(Element element, Path file, ModuleKind kind, String name) {
        Path moduleDirectory = file.getParent();

        List<Element> facets = Xml.grandchildElements(element, "facets", "facet");
        Optional<Element> javaFacet = facets.stream()
                .filter(facet -> facet.getAttribute("type").equals("java"))
                .findFirst();
        JavaCompile javaCompile = javaFacet.map(facet -> switch (facet.getAttribute("compile")) {
                    case "ext" -> JavaCompile.EXT;
                    case "off" -> JavaCompile.OFF;
                    default -> JavaCompile.MPS;
                })
                .orElse(JavaCompile.NONE);
        Optional<Path> classesDirectory = javaFacet
                .flatMap(facet -> Xml.childElements(facet, "classes").stream().findFirst())
                .map(classes -> classes.getAttribute("path"))
                .filter(path -> !path.isEmpty())
                .map(path -> expand(path, moduleDirectory));

        List<Path> modelRootDirectories = new ArrayList<>();
        for (Element modelRoot : Xml.grandchildElements(element, "models", "modelRoot")) {
            Path contentPath = expand(modelRoot.getAttribute("contentPath"), moduleDirectory);
            List<Element> sourceRoots = Xml.childElements(modelRoot, "sourceRoot");
            if (sourceRoots.isEmpty()) {
                modelRootDirectories.add(contentPath);
            } else {
                for (Element sourceRoot : sourceRoots) {
                    modelRootDirectories.add(contentPath.resolve(sourceRoot.getAttribute("location")).normalize());
                }
            }
        }

        List<ModuleDescriptor> generators = Xml.grandchildElements(element, "generators", "generator").stream()
                .map(generator -> {
                    String namespace = generator.getAttribute("namespace");
                    return readModule(
                            generator,
                            file,
                            ModuleKind.GENERATOR,
                            namespace.isEmpty() ? generator.getAttribute("name") : namespace);
                })
                .collect(Collectors.toList());

        return new ModuleDescriptor(
                kind,
                name,
                element.getAttribute("uuid"),
                file,
                moduleReferences(element, "dependencies", "dependency"),
                Xml.grandchildElements(element, "languageVersions", "language").stream()
                        .map(language -> languageId(language.getAttribute("slang")))
                        .flatMap(Optional::stream)
                        .collect(Collectors.toList()),
                moduleReferences(element, "extendedLanguages", "extendedLanguage"),
                moduleReferences(element, "runtime", "dependency"),
                generators,
                Xml.grandchildElements(element, "external-templates", "generator").stream()
                        .map(generator -> moduleId(generator.getAttribute("generatorUID")))
                        .collect(Collectors.toList()),
                javaCompile,
                classesDirectory,
                facets.stream().anyMatch(facet -> facet.getAttribute("type").equals("tests")),
                modelRootDirectories,
                List.of(),
                List.of(),
                List.of());
    }

    private static List<String> moduleReferences(Element element, String parentTagName, String tagName) {
        return Xml.grandchildElements(element, parentTagName, tagName).stream()
                .map(reference -> moduleId(reference.getTextContent()))
                .collect(Collectors.toList());
    }

    private static Path expand(String path, Path moduleDirectory) {
        return Path.of(path.replace(MODULE_MACRO, moduleDirectory.toString())).normalize();
    }

    /** The UUID of a module reference written as {@code uuid(name)}. */
    private static String moduleId(String reference) {
        String trimmed = reference.trim();
        int parenthesis = trimmed.indexOf('(');
        return parenthesis < 0 ? trimmed : trimmed.substring(0, parenthesis);
    }

    /** The UUID of a language reference written as {@code l:uuid:name}. */
    private static Optional<String> languageId(String slang) {
        String[] parts = slang.split(":", -1);
        return parts.length >= 3 && parts[0].equals("l") ? Optional.of(parts[1]) : Optional.empty();
    }
}
