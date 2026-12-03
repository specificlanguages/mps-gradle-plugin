package com.specificlanguages.mps.internal.modulemake

import org.w3c.dom.Element
import org.xml.sax.InputSource
import java.io.ByteArrayInputStream
import javax.xml.parsers.DocumentBuilderFactory

/**
 * A concept, property, child link or reference link of an MPS model, identified by its stable ids: the UUID of its
 * language and the long id of the concept, plus the long id of the feature for properties and links.
 */
internal data class MetaId(val language: String, val concept: Long, val feature: Long = 0)

/**
 * A node of an MPS model read from persistence version 9. [concept], property keys and link keys are resolved through
 * the model's registry, so they don't depend on the per-file short indexes.
 */
internal class ModelNode(
    val id: String,
    val concept: MetaId,
    val properties: Map<Long, String>,
    val children: List<Pair<Long, ModelNode>>,
    /** Link id to the id of the target node, for references to nodes of the same model only. */
    val localReferences: Map<Long, String>,
) {
    fun property(id: Long): String? = properties[id]

    fun children(linkId: Long): List<ModelNode> = children.filter { it.first == linkId }.map { it.second }

    fun child(linkId: Long): ModelNode? = children(linkId).firstOrNull()

    fun descendants(): Sequence<ModelNode> = sequence {
        for ((_, child) in children) {
            yield(child)
            yieldAll(child.descendants())
        }
    }
}

internal class ParsedModel(val roots: List<ModelNode>) {
    private val byId: Map<String, ModelNode> by lazy {
        roots.asSequence().flatMap { sequenceOf(it) + it.descendants() }.associateBy { it.id }
    }

    fun node(id: String): ModelNode? = byId[id]
}

/**
 * Parses an MPS model in XML persistence version 9 ([content] of the file named [fileName], used in messages).
 */
internal fun parseModelXml(content: ByteArray, fileName: String): ParsedModel {
    val document = newDocumentBuilder().parse(InputSource(ByteArrayInputStream(content)).apply { systemId = fileName })
    val root = document.documentElement
    if (root.tagName != "model") {
        throw MpsFileFormatException("$fileName is not an MPS model in XML persistence (root element <${root.tagName}>)")
    }
    val persistence = root.childElements("persistence").firstOrNull()?.getAttribute("version")
    if (persistence != "9") {
        throw MpsFileFormatException("$fileName uses model persistence version $persistence, only version 9 is supported")
    }

    val concepts = mutableMapOf<String, MetaId>()
    val features = mutableMapOf<String, MetaId>()
    root.childElements("registry").firstOrNull()?.childElements("language")?.forEach { language ->
        val languageId = language.getAttribute("id")
        for (concept in language.childElements("concept")) {
            val conceptId = concept.getAttribute("id").toLong()
            concepts[concept.getAttribute("index")] = MetaId(languageId, conceptId)
            for (feature in concept.childElements()) {
                if (feature.tagName in setOf("property", "child", "reference")) {
                    features[feature.getAttribute("index")] = MetaId(languageId, conceptId, feature.getAttribute("id").toLong())
                }
            }
        }
    }

    fun readNode(element: Element): ModelNode {
        val conceptIndex = element.getAttribute("concept")
        val concept = concepts[conceptIndex]
            ?: throw MpsFileFormatException("$fileName: concept index $conceptIndex is missing from the registry")
        val properties = mutableMapOf<Long, String>()
        val children = mutableListOf<Pair<Long, ModelNode>>()
        val references = mutableMapOf<Long, String>()
        for (child in element.childElements()) {
            when (child.tagName) {
                "property" -> features[child.getAttribute("role")]?.let { properties[it.feature] = child.getAttribute("value") }
                "ref" -> {
                    val target = child.getAttribute("node")
                    if (target.isNotEmpty()) {
                        features[child.getAttribute("role")]?.let { references[it.feature] = target }
                    }
                }
                "node" -> {
                    val role = features[child.getAttribute("role")]?.feature ?: -1L
                    children.add(role to readNode(child))
                }
            }
        }
        return ModelNode(element.getAttribute("id"), concept, properties, children, references)
    }

    return ParsedModel(root.childElements("node").map(::readNode))
}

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
