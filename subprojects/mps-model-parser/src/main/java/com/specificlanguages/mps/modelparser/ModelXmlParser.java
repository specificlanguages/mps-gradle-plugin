package com.specificlanguages.mps.modelparser;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import org.jspecify.annotations.Nullable;
import org.w3c.dom.Element;

/** Reads MPS models stored in XML persistence version 9, the format of {@code .mps} files. */
public final class ModelXmlParser {
    private static final Set<String> FEATURE_TAGS = Set.of("property", "child", "reference");
    /** Children of {@code <model>} that come after {@code <languages>}. */
    private static final Set<String> HEADER_END_TAGS = Set.of("imports", "registry", "node");

    private ModelXmlParser() {
    }

    /**
     * Parses the model file at {@code file}.
     *
     * @throws MpsFileFormatException if the file is not an MPS model in XML persistence version 9
     */
    public static ParsedModel parse(Path file) {
        try {
            return parse(Files.readAllBytes(file), file.toString());
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read " + file, e);
        }
    }

    /**
     * Parses {@code content}, a model file named {@code fileName} in messages.
     *
     * @throws MpsFileFormatException if the content is not an MPS model in XML persistence version 9
     */
    public static ParsedModel parse(byte[] content, String fileName) {
        Element root = Xml.parse(content, fileName).getDocumentElement();
        if (!root.getTagName().equals("model")) {
            throw new MpsFileFormatException(
                    fileName + " is not an MPS model in XML persistence (root element <" + root.getTagName() + ">)");
        }
        List<Element> persistenceElements = Xml.childElements(root, "persistence");
        String persistence = persistenceElements.isEmpty() ? null : persistenceElements.get(0).getAttribute("version");
        if (!"9".equals(persistence)) {
            throw new MpsFileFormatException(
                    fileName + " uses model persistence version " + persistence + ", only version 9 is supported");
        }

        String modelId = modelIdOf(root.getAttribute("ref"));
        Map<String, String> imports = new HashMap<>();
        for (Element imported : Xml.grandchildElements(root, "imports", "import")) {
            String index = imported.getAttribute("index");
            String importedModelId = modelIdOf(imported.getAttribute("ref"));
            if (!index.isEmpty() && !importedModelId.isEmpty()) {
                imports.put(index, importedModelId);
            }
        }

        Map<String, MetaId> concepts = new HashMap<>();
        Map<String, MetaId> features = new HashMap<>();
        for (Element language : Xml.grandchildElements(root, "registry", "language")) {
            String languageId = language.getAttribute("id");
            for (Element concept : Xml.childElements(language, "concept")) {
                long conceptId = parseId(concept.getAttribute("id"), fileName);
                concepts.put(concept.getAttribute("index"), new MetaId(languageId, conceptId));
                for (Element feature : Xml.childElements(concept)) {
                    if (FEATURE_TAGS.contains(feature.getTagName())) {
                        features.put(
                                feature.getAttribute("index"),
                                new MetaId(languageId, conceptId, parseId(feature.getAttribute("id"), fileName)));
                    }
                }
            }
        }

        List<ModelNode> roots = new ArrayList<>();
        for (Element node : Xml.childElements(root, "node")) {
            roots.add(readNode(node, modelId, imports, concepts, features, fileName));
        }
        return new ParsedModel(modelId, roots);
    }

    /**
     * Reads the languages, devkits and engaged languages in the header of the model file at {@code file}, without
     * reading the rest of the file. Works for {@code .mps} files and for the {@code .model} header files of the
     * file-per-root persistence.
     *
     * @throws MpsFileFormatException if the file is not well-formed XML up to the end of its {@code <languages>}
     */
    public static ModelLanguageImports readLanguageImports(Path file) {
        try (InputStream content = Files.newInputStream(file)) {
            return readLanguageImports(content, file.toString());
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read " + file, e);
        }
    }

    /**
     * Reads the languages, devkits and engaged languages in the header of {@code content}. {@code fileName} is the name
     * of the model file, for error messages. Reading stops at the end of the {@code <languages>} element, or at
     * {@code <imports>}, {@code <registry>} or the first root node if the model has no {@code <languages>}.
     *
     * @throws MpsFileFormatException if the content is not well-formed XML up to the end of its {@code <languages>}
     */
    public static ModelLanguageImports readLanguageImports(InputStream content, String fileName) {
        XMLInputFactory factory = Xml.newInputFactory();
        SortedSet<ModuleId> languages = new TreeSet<>();
        SortedSet<ModuleId> devKits = new TreeSet<>();
        SortedSet<ModuleId> engagedLanguages = new TreeSet<>();
        try {
            XMLStreamReader reader = factory.createXMLStreamReader(fileName, content);
            try {
                // The root element <model> holds <persistence> and <attribute>s, then <languages>, <imports>,
                // <registry> and the root nodes.
                int depth = 0;
                boolean inLanguages = false;
                while (reader.hasNext()) {
                    int event = reader.next();
                    if (event == XMLStreamConstants.START_ELEMENT) {
                        depth++;
                        String name = reader.getLocalName();
                        if (depth == 2) {
                            if (HEADER_END_TAGS.contains(name)) {
                                break;
                            }
                            inLanguages = name.equals("languages");
                        } else if (depth == 3 && inLanguages) {
                            if (name.equals("use")) {
                                addIfPresent(languages, reader.getAttributeValue(null, "id"));
                            } else if (name.equals("engage")) {
                                addIfPresent(engagedLanguages, reader.getAttributeValue(null, "id"));
                            } else if (name.equals("devkit")) {
                                String ref = reader.getAttributeValue(null, "ref");
                                if (ref != null) {
                                    addIfPresent(devKits, ModuleId.ofReference(ref).value());
                                }
                            }
                        }
                    } else if (event == XMLStreamConstants.END_ELEMENT) {
                        depth--;
                        if (depth == 1 && inLanguages) {
                            break;
                        }
                    }
                }
            } finally {
                reader.close();
            }
        } catch (XMLStreamException e) {
            throw new MpsFileFormatException(fileName + " is not well-formed XML: " + e.getMessage(), e);
        }
        return new ModelLanguageImports(languages, devKits, engagedLanguages);
    }

    private static void addIfPresent(Set<ModuleId> ids, @Nullable String id) {
        if (id != null && !id.isEmpty()) {
            ids.add(new ModuleId(id));
        }
    }

    private static ModelNode readNode(
            Element element,
            String modelId,
            Map<String, String> imports,
            Map<String, MetaId> concepts,
            Map<String, MetaId> features,
            String fileName) {
        String conceptIndex = element.getAttribute("concept");
        MetaId concept = concepts.get(conceptIndex);
        if (concept == null) {
            throw new MpsFileFormatException(
                    fileName + ": concept index " + conceptIndex + " is missing from the registry");
        }
        Map<Long, String> properties = new HashMap<>();
        List<ModelNode.Child> children = new ArrayList<>();
        Map<Long, NodeReference> references = new HashMap<>();
        for (Element child : Xml.childElements(element)) {
            MetaId feature = features.get(child.getAttribute("role"));
            switch (child.getTagName()) {
                case "property" -> {
                    if (feature != null) {
                        properties.put(feature.feature(), child.getAttribute("value"));
                    }
                }
                case "ref" -> {
                    if (feature != null) {
                        String target = child.getAttribute("node");
                        if (!target.isEmpty()) {
                            references.put(feature.feature(), new NodeReference(modelId, target));
                        } else {
                            String to = child.getAttribute("to");
                            int colon = to.indexOf(':');
                            if (colon > 0 && colon < to.length() - 1) {
                                String importedModelId = imports.get(to.substring(0, colon));
                                if (importedModelId != null) {
                                    references.put(
                                            feature.feature(),
                                            new NodeReference(importedModelId, to.substring(colon + 1)));
                                }
                            }
                        }
                    }
                }
                case "node" -> children.add(new ModelNode.Child(
                        feature == null ? -1L : feature.feature(),
                        readNode(child, modelId, imports, concepts, features, fileName)));
                default -> {
                }
            }
        }
        return new ModelNode(element.getAttribute("id"), concept, properties, children, references);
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

    private static long parseId(String id, String fileName) {
        try {
            return Long.parseLong(id);
        } catch (NumberFormatException e) {
            throw new MpsFileFormatException(fileName + ": invalid id '" + id + "' in the registry", e);
        }
    }
}
