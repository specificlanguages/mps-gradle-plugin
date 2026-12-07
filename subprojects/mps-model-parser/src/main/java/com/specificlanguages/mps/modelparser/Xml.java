package com.specificlanguages.mps.modelparser;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.jspecify.annotations.Nullable;

final class Xml {
    private Xml() {
    }

    /** Parses {@code content}, naming it {@code fileName} in messages. Document type declarations are rejected. */
    static Document parse(byte[] content, String fileName) {
        DocumentBuilder builder;
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(false);
            factory.setValidating(false);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            builder = factory.newDocumentBuilder();
        } catch (ParserConfigurationException e) {
            throw new IllegalStateException(e);
        }
        InputSource source = new InputSource(new ByteArrayInputStream(content));
        source.setSystemId(fileName);
        try {
            return builder.parse(source);
        } catch (SAXException | IOException e) {
            throw new MpsFileFormatException(fileName + " is not well-formed XML: " + e.getMessage(), e);
        }
    }

    /** The child elements of {@code element}. */
    static List<Element> childElements(Element element) {
        return childElements(element, null);
    }

    /** The child elements of {@code element} with the given tag name, or all of them if {@code tagName} is null. */
    static List<Element> childElements(Element element, @Nullable String tagName) {
        List<Element> result = new ArrayList<>();
        for (Node child = element.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (child instanceof Element childElement
                    && (tagName == null || childElement.getTagName().equals(tagName))) {
                result.add(childElement);
            }
        }
        return result;
    }

    /** The child elements named {@code tagName} of the child elements named {@code parentTagName}. */
    static List<Element> grandchildElements(Element element, String parentTagName, String tagName) {
        List<Element> result = new ArrayList<>();
        for (Element parent : childElements(element, parentTagName)) {
            result.addAll(childElements(parent, tagName));
        }
        return result;
    }
}
