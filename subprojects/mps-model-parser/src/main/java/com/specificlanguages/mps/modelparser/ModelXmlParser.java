package com.specificlanguages.mps.modelparser;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.w3c.dom.Element;

/** Reads MPS models stored in XML persistence version 9, the format of {@code .mps} files. */
public final class ModelXmlParser {
    private static final Set<String> FEATURE_TAGS = Set.of("property", "child", "reference");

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
            roots.add(readNode(node, concepts, features, fileName));
        }
        return new ParsedModel(roots);
    }

    private static ModelNode readNode(
            Element element, Map<String, MetaId> concepts, Map<String, MetaId> features, String fileName) {
        String conceptIndex = element.getAttribute("concept");
        MetaId concept = concepts.get(conceptIndex);
        if (concept == null) {
            throw new MpsFileFormatException(
                    fileName + ": concept index " + conceptIndex + " is missing from the registry");
        }
        Map<Long, String> properties = new HashMap<>();
        List<ModelNode.Child> children = new ArrayList<>();
        Map<Long, String> references = new HashMap<>();
        for (Element child : Xml.childElements(element)) {
            MetaId feature = features.get(child.getAttribute("role"));
            switch (child.getTagName()) {
                case "property" -> {
                    if (feature != null) {
                        properties.put(feature.feature(), child.getAttribute("value"));
                    }
                }
                case "ref" -> {
                    String target = child.getAttribute("node");
                    if (feature != null && !target.isEmpty()) {
                        references.put(feature.feature(), target);
                    }
                }
                case "node" -> children.add(new ModelNode.Child(
                        feature == null ? -1L : feature.feature(), readNode(child, concepts, features, fileName)));
                default -> {
                }
            }
        }
        return new ModelNode(element.getAttribute("id"), concept, properties, children, references);
    }

    private static long parseId(String id, String fileName) {
        try {
            return Long.parseLong(id);
        } catch (NumberFormatException e) {
            throw new MpsFileFormatException(fileName + ": invalid id '" + id + "' in the registry", e);
        }
    }
}
