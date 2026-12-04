package com.specificlanguages.mps.internal.modulemake

import org.w3c.dom.Element
import javax.xml.parsers.DocumentBuilderFactory

internal class MpsFileFormatException(message: String) : RuntimeException(message)

internal fun newDocumentBuilder() = DocumentBuilderFactory.newInstance().apply {
    isNamespaceAware = false
    isValidating = false
    setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
}.newDocumentBuilder()

internal fun Element.childElements(tagName: String? = null): List<Element> {
    val result = mutableListOf<Element>()
    var child = firstChild
    while (child != null) {
        if (child is Element && (tagName == null || child.tagName == tagName)) {
            result.add(child)
        }
        child = child.nextSibling
    }
    return result
}
