package com.specificlanguages.mps.modelparser;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

/**
 * A node of an MPS model. Its concept and the keys of its properties, children and references are resolved through the
 * registry of the model, so they don't depend on the short indexes of the model file.
 */
public final class ModelNode {
    private final String id;
    private final MetaId concept;
    private final Map<Long, String> properties;
    private final List<Child> children;
    private final Map<Long, NodeReference> references;

    /**
     * A child of a node in a child link.
     *
     * @param link the id of the child link, or -1 if the link is missing from the registry
     * @param node the child node
     */
    public record Child(long link, ModelNode node) {
        public Child {
            Objects.requireNonNull(node, "node");
        }
    }

    /**
     * @param properties property id to value
     * @param children children in model order
     * @param references reference link id to the target node, for references to nodes of this model or imported models
     */
    public ModelNode(
            String id,
            MetaId concept,
            Map<Long, String> properties,
            List<Child> children,
            Map<Long, NodeReference> references) {
        this.id = Objects.requireNonNull(id, "id");
        this.concept = Objects.requireNonNull(concept, "concept");
        this.properties = Map.copyOf(properties);
        this.children = List.copyOf(children);
        this.references = Map.copyOf(references);
    }

    /** The id of the node in the model, as written in the model file. */
    public String id() {
        return id;
    }

    public MetaId concept() {
        return concept;
    }

    /** Property id to value. */
    public Map<Long, String> properties() {
        return properties;
    }

    /** The children of the node in all links, in model order. */
    public List<Child> children() {
        return children;
    }

    /** Reference link id to the target node, for references to nodes of this model or imported models. */
    public Map<Long, NodeReference> references() {
        return references;
    }

    /** The value of the property with the given id, or null if the node doesn't set it. */
    public @Nullable String property(long propertyId) {
        return properties.get(propertyId);
    }

    /** The children in the child link with the given id. */
    public List<ModelNode> children(long linkId) {
        return children.stream().filter(child -> child.link() == linkId).map(Child::node).collect(Collectors.toList());
    }

    /** The first child in the child link with the given id, or null if there is none. */
    public @Nullable ModelNode child(long linkId) {
        for (Child child : children) {
            if (child.link() == linkId) {
                return child.node();
            }
        }
        return null;
    }

    /**
     * The target node that the reference link with the given id points to, or null if the link is not set or points to
     * an unknown import.
     */
    public @Nullable NodeReference reference(long linkId) {
        return references.get(linkId);
    }

    /** All descendants of the node, depth first, in model order. */
    public Stream<ModelNode> descendants() {
        return children.stream()
                .map(Child::node)
                .flatMap(child -> Stream.concat(Stream.of(child), child.descendants()));
    }

    @Override
    public String toString() {
        return "ModelNode(" + id + ", " + concept + ")";
    }
}
