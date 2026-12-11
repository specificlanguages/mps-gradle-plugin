package com.specificlanguages.mps.modelparser;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.stream.XMLInputFactory;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.jspecify.annotations.Nullable;

/**
 * XML parsing with the implementations of the JDK. The parser creates the default factories of the JDK instead of
 * looking up factories, because a lookup scans the context class loader for providers, which takes longer than parsing
 * a model header or a module descriptor when the class loader has many jars, as in Gradle.
 */
final class Xml {
    /** A document builder for each thread, because document builders are not thread-safe. */
    private static final ThreadLocal<DocumentBuilder> BUILDER = ThreadLocal.withInitial(Xml::newBuilder);

    private Xml() {
    }

    /**
     * A new StAX factory that rejects document type declarations and external entities. The factory is not shared,
     * because {@link XMLInputFactory} makes no promise of thread safety.
     */
    static XMLInputFactory newInputFactory() {
        XMLInputFactory factory = XMLInputFactory.newDefaultFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        return factory;
    }

    private static DocumentBuilder newBuilder() {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newDefaultInstance();
            factory.setNamespaceAware(false);
            factory.setValidating(false);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            return factory.newDocumentBuilder();
        } catch (ParserConfigurationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Parses {@code content}, naming it {@code fileName} in messages. Document type declarations are rejected. */
    static Document parse(byte[] content, String fileName) {
        DocumentBuilder builder = BUILDER.get();
        builder.reset();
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
