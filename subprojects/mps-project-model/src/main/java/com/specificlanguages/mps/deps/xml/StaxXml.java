package com.specificlanguages.mps.deps.xml;

import java.io.InputStream;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import org.jspecify.annotations.Nullable;

/**
 * StAX XML parsing helpers using the JDK's default factory directly (avoiding service-loader scans over large Gradle
 * classpaths) and rejecting document type declarations and external entities.
 */
final class StaxXml {
    private StaxXml() {}

    static XMLStreamReader openReader(InputStream content, String fileName) throws XMLStreamException {
        XMLInputFactory factory = XMLInputFactory.newDefaultFactory();
        factory.setProperty(XMLInputFactory.IS_NAMESPACE_AWARE, false);
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        return factory.createXMLStreamReader(fileName, content);
    }

    /** Advances to the root {@code START_ELEMENT}, rejecting any DTD or empty document. */
    static String moveToRootElement(XMLStreamReader reader, String fileName) throws XMLStreamException {
        while (reader.hasNext()) {
            int event = reader.next();
            if (event == XMLStreamConstants.DTD) {
                throw new MpsFileFormatException(fileName + " contains a document type declaration, which is rejected");
            }
            if (event == XMLStreamConstants.START_ELEMENT) {
                return reader.getLocalName();
            }
        }
        throw new MpsFileFormatException(fileName + " has no root XML element");
    }

    /**
     * Advances within the current element to the next direct child {@code START_ELEMENT} and returns its local name, or
     * returns {@code null} after consuming the current element's closing {@code END_ELEMENT}. Callers must consume each
     * returned child element (by recursing into a reader method or calling {@link #skipElement}) before calling this
     * method again.
     */
    static @Nullable String nextChildElement(XMLStreamReader reader) throws XMLStreamException {
        while (reader.hasNext()) {
            int event = reader.next();
            if (event == XMLStreamConstants.START_ELEMENT) {
                return reader.getLocalName();
            }
            if (event == XMLStreamConstants.END_ELEMENT) {
                return null;
            }
        }
        return null;
    }

    /** Advances from the current {@code START_ELEMENT} past its matching {@code END_ELEMENT}. */
    static void skipElement(XMLStreamReader reader) throws XMLStreamException {
        int depth = 1;
        while (depth > 0 && reader.hasNext()) {
            int event = reader.next();
            if (event == XMLStreamConstants.START_ELEMENT) {
                depth++;
            } else if (event == XMLStreamConstants.END_ELEMENT) {
                depth--;
            }
        }
    }

    static @Nullable String attr(XMLStreamReader reader, String name) {
        return reader.getAttributeValue(null, name);
    }

    static String attrOrEmpty(XMLStreamReader reader, String name) {
        String value = reader.getAttributeValue(null, name);
        return value == null ? "" : value;
    }
}
